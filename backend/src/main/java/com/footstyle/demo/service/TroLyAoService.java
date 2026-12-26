package com.footstyle.demo.service;

import com.footstyle.demo.entity.DotGiamGia;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.entity.MauSac;
import com.footstyle.demo.entity.PhieuGiamGia;
import com.footstyle.demo.entity.SanPham;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.repository.DotGiamGiaRepository;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.PhieuGiamGiaRepository;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trợ lý ảo (Chat AI) trả lời khách TỪ DỮ LIỆU THẬT của cửa hàng theo luật viết sẵn. Có khóa Claude API thì {@link TroLyAiService} trả lời
 * trước, lớp này lo các câu cần chính xác (tra đơn, chuyển nhân viên, nút gợi ý) và trả lời thay khi Claude lỗi hoặc chưa có khóa.
 * Hiểu tiếng Việt có dấu hoặc không dấu. Nhận biết theo thứ tự:
 *  1. muốn gặp nhân viên -> chuyển cho nhân viên;
 *  2. tra cứu đơn (mã HDxx + SĐT đúng của đơn, không lộ đơn của người khác);
 *  3. khuyến mãi (phiếu giảm giá công khai đang chạy, đợt giảm giá);
 *  4. câu hỏi thường gặp (giao hàng, đổi trả, thanh toán, giờ mở cửa, địa chỉ, căng cước);
 *  5. tìm sản phẩm theo thương hiệu, loại, trọng lượng (3U/4U...), khoảng giá, lối chơi (tấn công / phòng thủ / người mới), tên sản phẩm;
 *  6. lời chào; không hiểu thì gợi ý câu hỏi và mời gặp nhân viên.
 */
@Service
public class TroLyAoService {

    /**
     * Câu trả lời: nội dung + có chuyển cho nhân viên không + các câu gợi ý bấm nhanh + id sản phẩm hiện thành THẺ (ảnh, tên, giá)
     * bấm được sang trang chi tiết (cô review 14/11: "trả về từng thẻ sản phẩm", không phải đoạn chữ dài).
     */
    /**
     * {@code giaThe}: giá hiện trên thẻ theo id sản phẩm = giá thấp nhất của các phân loại KHỚP bộ lọc (vd hỏi "từ 3 triệu" thì
     * thẻ hiện giá phân loại 3 triệu, không hiện giá rẻ nhất của cả mẫu). Không có thì thẻ hiện giá thấp nhất của mẫu.
     */
    public record TraLoi(String noiDung, boolean chuyenNhanVien, List<String> goiY, List<Integer> sanPham, Map<Integer, Long> giaThe) {
        public TraLoi(String noiDung, boolean chuyenNhanVien, List<String> goiY) {
            this(noiDung, chuyenNhanVien, goiY, List.of(), Map.of());
        }

        public TraLoi(String noiDung, boolean chuyenNhanVien, List<String> goiY, List<Integer> sanPham) {
            this(noiDung, chuyenNhanVien, goiY, sanPham, Map.of());
        }

        /** Nội dung lưu vào tin nhắn: thêm dòng "[[SP:12@3000000,15]]" ở cuối (id, kèm "@giá" nếu có) để khung chat vẽ thẻ sản phẩm. */
        public String noiDungLuu() {
            if (sanPham == null || sanPham.isEmpty()) return noiDung;
            return noiDung + "\n" + MO_THE_SP + String.join(",", sanPham.stream()
                    .map(id -> giaThe != null && giaThe.get(id) != null ? id + "@" + giaThe.get(id) : String.valueOf(id)).toList()) + "]]";
        }
    }

    /** Đánh dấu danh sách thẻ sản phẩm trong nội dung tin (khớp frontend utils/chat.js tachTheSanPham). */
    public static final String MO_THE_SP = "[[SP:";

    /** Thông tin cuộc chat để trả lời đúng người (tên, SĐT khách đã nhập khi bắt đầu chat). */
    public record NguCanh(String tenKhach, String sdtKhach) {
    }

    public static final List<String> GOI_Y_MAC_DINH = List.of("Vợt dưới 3 triệu", "Vợt tấn công", "Khuyến mãi hôm nay",
            "Tư vấn đơn hàng đã đặt", "Gặp nhân viên");
    static final int DO_DAI_TOI_DA = 1900;
    /** Gợi ý mở hộp chọn đơn hàng của khách (khung chat bắt chữ này để mở danh sách đơn). */
    public static final String GOI_Y_CHON_DON = "Chọn đơn hàng của tôi";
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final SanPhamChiTietRepository spctRepo;
    private final GiamGiaApDungService giamGiaService;
    private final PhieuGiamGiaRepository phieuRepo;
    private final DotGiamGiaRepository dotRepo;
    private final HoaDonRepository hoaDonRepo;
    private final String tenCuaHang;
    private final String diaChi;
    private final String hotline;
    private final String gioMoCua;
    private Clock dongHo = Clock.systemDefaultZone();

    /** Cài đặt miễn phí vận chuyển theo giá trị đơn. Nạp bằng setter để không đổi hàm khởi tạo của lớp; chưa nạp (test) thì coi như đang tắt. */
    private CaiDatVanChuyenService caiDatVanChuyen = CaiDatVanChuyenService.trongBoNho(false, Long.MAX_VALUE);

    @org.springframework.beans.factory.annotation.Autowired
    public void setCaiDatVanChuyen(CaiDatVanChuyenService caiDatVanChuyen) {
        this.caiDatVanChuyen = caiDatVanChuyen;
    }

    private PhiVanChuyenService phiVanChuyen;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPhiVanChuyen(PhiVanChuyenService phiVanChuyen) {
        this.phiVanChuyen = phiVanChuyen;
    }

    /** Số lượng đã bán để trả lời "vợt bán chạy" (cùng cách tính với trang chủ). Chưa nạp (test) thì xếp theo giá. */
    private HoaDonChiTietRepository hoaDonChiTietRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHoaDonChiTietRepo(HoaDonChiTietRepository hoaDonChiTietRepo) {
        this.hoaDonChiTietRepo = hoaDonChiTietRepo;
    }

    private TroLyClaude claude;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setClaude(TroLyClaude claude) {
        this.claude = claude;
    }

    /** Số ngày tính "bán chạy", khớp CuaHangService.BAN_CHAY_SO_NGAY (trang chủ). */
    static final int BAN_CHAY_SO_NGAY = 30;

    public TroLyAoService(SanPhamChiTietRepository spctRepo, GiamGiaApDungService giamGiaService, PhieuGiamGiaRepository phieuRepo,
                          DotGiamGiaRepository dotRepo, HoaDonRepository hoaDonRepo,
                          @Value("${app.cua-hang.ten:FootStyle}") String tenCuaHang,
                          @Value("${app.cua-hang.dia-chi:}") String diaChi,
                          @Value("${app.cua-hang.hotline:}") String hotline,
                          @Value("${app.cua-hang.gio-mo-cua:}") String gioMoCua) {
        this.spctRepo = spctRepo;
        this.giamGiaService = giamGiaService;
        this.phieuRepo = phieuRepo;
        this.dotRepo = dotRepo;
        this.hoaDonRepo = hoaDonRepo;
        this.tenCuaHang = tenCuaHang;
        this.diaChi = diaChi;
        this.hotline = hotline;
        this.gioMoCua = gioMoCua;
    }

    void datDongHo(Clock dongHo) {
        this.dongHo = dongHo;
    }

    /** Lời chào khi khách bắt đầu chat. */
    public TraLoi loiChao(String tenKhach) {
        String ten = tenKhach == null || tenKhach.isBlank() ? "bạn" : tenKhach.trim();
        return new TraLoi("Xin chào " + ten + "! Mình là trợ lý ảo của " + tenCuaHang + ". Mình có thể giúp bạn:\n"
                + "• Tìm vợt, phụ kiện theo hãng, giá, lối chơi (vd: \"vợt Yonex dưới 3 triệu\", \"vợt tấn công 4U\")\n"
                + "• Xem khuyến mãi, mã giảm giá đang có\n"
                + "• Tư vấn về đơn hàng đã đặt (bấm \"Tư vấn đơn hàng đã đặt\" để chọn đơn, hoặc gửi mã đơn, vd: HD12)\n"
                + "• Giải đáp giao hàng, đổi trả, thanh toán\n"
                + "Cần nói chuyện với nhân viên thì bấm \"Gặp nhân viên\" nhé."
                + (claude != null && claude.bat() ? "\nCâu trả lời do AI soạn từ dữ liệu cửa hàng, bạn đừng gửi mật khẩu hay số thẻ ở đây." : ""),
                false, GOI_Y_MAC_DINH);
    }

    /* ===================== Phần dùng chung với Claude ===================== */

    /** Chữ trên các nút gợi ý: đã có câu trả lời đúng sẵn, không cần hỏi Claude. */
    private static final Set<String> NUT_GOI_Y = java.util.stream.Stream.concat(GOI_Y_MAC_DINH.stream(), java.util.stream.Stream.of(GOI_Y_CHON_DON,
            "Vợt đang giảm giá", "Giờ mở cửa", "Địa chỉ cửa hàng", "Hủy / đổi đơn", "Vợt cho người mới")).map(TroLyAoService::chuanHoa)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private static String chuanHoa(String s) {
        return " " + BanHangService.boDau(s).replaceAll("[^a-z0-9.,/\\- ]", " ").replaceAll("\\s+", " ").trim() + " ";
    }

    private static boolean muonGapNhanVien(String t) {
        return coMot(t, "nhan vien", "tu van vien", "nguoi that", "gap nguoi", "noi chuyen voi nguoi", "goi lai cho toi", "tu van truc tiep");
    }

    /** Câu luôn trả lời theo luật: trống, đòi gặp nhân viên, có mã đơn (dữ liệu riêng của khách), bấm nút gợi ý. */
    static boolean nenTheoLuat(String cauHoi) {
        String t = chuanHoa(cauHoi);
        return t.isBlank() || muonGapNhanVien(t) || MA_DON.matcher(t).find() || NUT_GOI_Y.contains(t);
    }

    /** Dữ liệu gửi kèm câu hỏi cho Claude; idConHang: sản phẩm còn hàng, được phép hiện thẻ. */
    record DuLieu(String tenCuaHang, String noiDung, Set<Integer> idConHang) {
    }

    /**
     * Toàn bộ sản phẩm đang bán (giá sau đợt giảm), khuyến mãi công khai và chính sách, viết thành chữ. Không có thông tin khách, đơn hàng,
     * phiếu cá nhân, số tồn cụ thể (chỉ còn hàng / sắp hết / hết). Thứ tự cố định để phần này giống nhau giữa các câu hỏi.
     */
    @Transactional(readOnly = true)
    public DuLieu duLieuChoAi() {
        Map<Long, Double> giam = giamGiaService.phanTramTheoBienThe(LocalDateTime.now(dongHo));
        Set<Integer> conHang = new LinkedHashSet<>();
        Map<Integer, String> ten = new LinkedHashMap<>();
        StringBuilder sb = new StringBuilder("## Sản phẩm đang bán\n");
        for (List<SanPhamChiTiet> nhom : new java.util.TreeMap<>(nhomDangBan()).values()) {
            SanPham sp = nhom.get(0).getSanPham();
            ten.put(sp.getId(), sp.getTenSanPham());
            sb.append('[').append(sp.getId()).append("] ").append(sp.getTenSanPham());
            if (sp.getThuongHieu() != null) sb.append(" | hãng ").append(sp.getThuongHieu().getTen());
            if (sp.getDanhMuc() != null) sb.append(" | ").append(sp.getDanhMuc().getTen());
            if (sp.getDiemCanBang() != null && !NhomDanhMuc.laKhongApDung(sp.getDiemCanBang().getTen())) sb.append(" | ").append(sp.getDiemCanBang().getTen());
            if (sp.getDoCung() != null && !NhomDanhMuc.laKhongApDung(sp.getDoCung().getTen())) sb.append(" | độ cứng: ").append(sp.getDoCung().getTen());
            sb.append('\n');
            nhom.stream().sorted(Comparator.comparing(SanPhamChiTiet::getId)).forEach(c -> {
                double pt = giam.getOrDefault(c.getId().longValue(), 0.0);
                long goc = c.getGiaBan() == null ? 0 : c.getGiaBan();
                int ton = c.getSoLuongTon() == null ? 0 : c.getSoLuongTon();
                if (ton > 0) conHang.add(sp.getId());
                String pl = BanHangService.phanLoai(c);
                sb.append("- ").append(pl.isBlank() ? c.getMaSpct() : pl).append(": ").append(tien(PhieuApDung.giaSauDot(goc, pt)));
                if (pt > 0) sb.append(" (đang giảm ").append(phanTram(pt)).append(", giá gốc ").append(tien(goc)).append(')');
                sb.append(ton <= 0 ? ", hết hàng" : ton <= 3 ? ", sắp hết" : ", còn hàng").append('\n');
            });
            if (sp.getMoTa() != null && !sp.getMoTa().isBlank()) {
                String moTa = sp.getMoTa().trim().replaceAll("\\s+", " ");
                sb.append("  Mô tả: ").append(moTa.length() > 300 ? moTa.substring(0, 300) + "…" : moTa).append('\n');
            }
        }
        if (hoaDonChiTietRepo != null) {
            List<String> chay = soLuongDaBan().entrySet().stream().filter(e -> ten.containsKey(e.getKey()))
                    .sorted(Map.Entry.<Integer, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(8)
                    .map(e -> "[" + e.getKey() + "] " + ten.get(e.getKey())).toList();
            if (!chay.isEmpty()) sb.append("\n## Bán chạy nhất ").append(BAN_CHAY_SO_NGAY).append(" ngày qua, nhiều nhất trước\n").append(String.join("\n", chay)).append('\n');
        }
        sb.append("\n## Khuyến mãi\n").append(khuyenMai().noiDung()).append("\n\n## Thông tin và chính sách của cửa hàng\n");
        for (String t : List.of(" dia chi ", " giao hang ", " huy don ", " thanh toan ", " cang day ")) sb.append(cauHoiThuongGap(t).noiDung()).append("\n\n");
        return new DuLieu(tenCuaHang, sb.toString().trim(), conHang);
    }

    @Transactional(readOnly = true)
    public TraLoi traLoi(String cauHoi, NguCanh nc) {
        String t = chuanHoa(cauHoi);
        if (t.isBlank()) return new TraLoi("Bạn cần mình giúp gì ạ?", false, GOI_Y_MAC_DINH);

        if (muonGapNhanVien(t)) {
            return new TraLoi("Mình đã chuyển cuộc trò chuyện cho nhân viên. Bạn vui lòng đợi trong giây lát, nhân viên sẽ trả lời ngay tại đây.",
                    true, List.of());
        }
        TraLoi don = traCuuDon(t, nc);
        if (don != null) return cat(don);
        boolean nhacSanPham = coMot(t, " vot", "san pham", "qua cau", "ong cau", " balo", " tui ", " ao ", " quan ", "phu kien");
        if (!nhacSanPham && coMot(t, "khuyen mai", "giam gia", "voucher", "ma giam", " sale ", "uu dai", "phieu giam", "dang giam")) {
            return cat(khuyenMai());
        }
        TraLoi hoi = cauHoiThuongGap(t);
        if (hoi != null) return hoi;
        TraLoi ss = soSanh(t);
        if (ss != null) return cat(ss);
        TraLoi sp = timSanPham(cauHoi, t);
        if (sp != null) return cat(sp);
        if (coMot(t, " xin chao ", " chao ", " hello ", " hi ", " alo ", " shop oi ")) return loiChao(nc == null ? null : nc.tenKhach());
        if (coMot(t, " cam on ", " thanks ", " thank ", " ok ", " oke ")) {
            return new TraLoi("Cảm ơn bạn đã quan tâm " + tenCuaHang + "! Bạn cần hỗ trợ thêm gì cứ nhắn mình nhé.", false, GOI_Y_MAC_DINH);
        }
        return new TraLoi("Xin lỗi, mình chưa hiểu câu hỏi. Bạn thử hỏi theo các gợi ý bên dưới, hoặc bấm \"Gặp nhân viên\" để được tư vấn trực tiếp.",
                false, GOI_Y_MAC_DINH);
    }

    /* ===================== Tra cứu đơn ===================== */

    static final Pattern MA_DON = Pattern.compile("\\bhd\\s*-?\\s*(\\d{1,9})\\b");
    /** Cùng quy tắc với QuyTacDuLieu.SDT: 10 chữ số, bắt đầu bằng 0. */
    static final Pattern SDT = Pattern.compile("\\b(0\\d{9})\\b");

    TraLoi traCuuDon(String t, NguCanh nc) {
        Matcher m = MA_DON.matcher(t);
        boolean hoiDon = coMot(t, "don hang", "kiem tra don", "tra don", "don cua toi", "tinh trang don", "theo doi don", "ma don", "van don");
        if (!m.find()) {
            return hoiDon ? new TraLoi("Bạn chọn đơn cần tư vấn trong danh sách đơn của bạn, hoặc gửi mã đơn (vd: HD12) để mình kiểm tra nhé.",
                    false, List.of(GOI_Y_CHON_DON, "Gặp nhân viên")) : null;
        }
        String maGo = "HD" + m.group(1);
        String ma = MaUtil.dinhDang("HD", Long.parseLong(m.group(1)));
        Matcher ms = SDT.matcher(t);
        String sdt = ms.find() ? ms.group(1) : nc == null ? null : nc.sdtKhach();
        Optional<HoaDon> hd = hoaDonRepo.findFirstByMaHoaDonIgnoreCase(maGo);
        if (hd.isEmpty() && !ma.equals(maGo)) hd = hoaDonRepo.findFirstByMaHoaDonIgnoreCase(ma);
        if (hd.isEmpty() || sdt == null || !dungSdt(hd.get(), sdt)) {
            // Không nói rõ là sai mã hay sai SĐT để người khác không dò được đơn
            return new TraLoi("Mình không tìm thấy đơn " + ma + " khớp với số điện thoại " + (sdt == null ? "của bạn" : an(sdt))
                    + ". Bạn kiểm tra lại mã đơn và số điện thoại đặt hàng, hoặc bấm \"Gặp nhân viên\" để được hỗ trợ.", false, List.of("Gặp nhân viên"));
        }
        HoaDon h = hd.get();
        StringBuilder sb = new StringBuilder();
        sb.append("Đơn ").append(h.getMaHoaDon()).append(" (")
                .append(Integer.valueOf(HoaDon.GIAO_HANG).equals(h.getLoaiDon()) ? "đặt online" : "mua tại quầy").append("):\n");
        sb.append("• Trạng thái: ").append(HoaDonLuongTrangThai.ten(h.getTrangThai())).append('\n');
        if (h.getNgayTao() != null) sb.append("• Ngày đặt: ").append(h.getNgayTao().format(NGAY)).append('\n');
        sb.append("• Tổng thanh toán: ").append(tien(h.getThanhTien() == null ? 0 : h.getThanhTien().longValue())).append('\n');
        if (Integer.valueOf(HoaDon.GIAO_HANG).equals(h.getLoaiDon()) && h.getDonViVanChuyen() != null) {
            sb.append("• Đơn vị vận chuyển: ").append(h.getDonViVanChuyen()).append('\n');
        }
        if (h.getNgayGiaoDuKien() != null && Integer.valueOf(HoaDon.DANG_GIAO).equals(h.getTrangThai())) {
            sb.append("• Dự kiến giao: ").append(h.getNgayGiaoDuKien().format(NGAY)).append('\n');
        }
        sb.append("Cần hỗ trợ thêm về đơn này, bạn bấm \"Gặp nhân viên\" nhé.");
        return new TraLoi(sb.toString(), false, List.of("Gặp nhân viên"));
    }

    private static boolean dungSdt(HoaDon h, String sdt) {
        KhachHang kh = h.getKhachHang();
        return (kh != null && sdt.equals(kh.getSdt())) || sdt.equals(h.getSdtNguoiNhan());
    }

    /** 0912345678 -> 0912***678 */
    static String an(String sdt) {
        return sdt.length() < 7 ? sdt : sdt.substring(0, 4) + "***" + sdt.substring(sdt.length() - 3);
    }

    /* ===================== Khuyến mãi ===================== */

    TraLoi khuyenMai() {
        LocalDateTime now = LocalDateTime.now(dongHo);
        List<String> dong = new ArrayList<>();
        for (PhieuGiamGia p : phieuRepo.findAll()) {
            if (!Integer.valueOf(PhieuGiamGia.DOI_TUONG_TAT_CA).equals(p.getDoiTuongApDung())) continue; // phiếu cá nhân: không công khai
            if (PhieuApDung.lyDoKhongDung(p, Long.MAX_VALUE / 4, now, false, false, 0) != null) continue;
            String giam = Integer.valueOf(PhieuGiamGia.LOAI_PHAN_TRAM).equals(p.getLoaiGiam())
                    ? "giảm " + p.getGiaTriGiam() + "%" + (p.getGiamToiDa() != null ? " (tối đa " + tien(p.getGiamToiDa()) + ")" : "")
                    : "giảm " + tien(p.getGiaTriGiam() == null ? 0 : p.getGiaTriGiam());
            String dk = p.getGiaTriDonHangToiThieu() != null && p.getGiaTriDonHangToiThieu() > 0
                    ? " cho đơn từ " + tien(p.getGiaTriDonHangToiThieu()) : "";
            dong.add("• Mã " + p.getMaPhieu() + ": " + giam + dk + (p.getNgayKetThuc() != null ? ", đến " + p.getNgayKetThuc().format(NGAY) : ""));
            if (dong.size() >= 5) break;
        }
        List<String> dot = new ArrayList<>();
        for (DotGiamGia d : dotRepo.findAll()) {
            if (!Integer.valueOf(1).equals(d.getTrangThai()) || d.getNgayBatDau() == null || d.getNgayKetThuc() == null) continue;
            if (now.isBefore(d.getNgayBatDau()) || now.isAfter(d.getNgayKetThuc())) continue;
            dot.add("• " + d.getTenDot() + ": giảm đến " + d.getPhanTramGiamDot() + "%, đến " + d.getNgayKetThuc().format(NGAY));
            if (dot.size() >= 5) break;
        }
        if (dong.isEmpty() && dot.isEmpty()) {
            return new TraLoi("Hiện cửa hàng chưa có chương trình khuyến mãi công khai nào. Bạn theo dõi thêm nhé!", false, List.of("Vợt dưới 3 triệu"));
        }
        StringBuilder sb = new StringBuilder();
        if (!dong.isEmpty()) sb.append("Mã giảm giá đang dùng được (nhập khi thanh toán, mỗi đơn 1 mã):\n").append(String.join("\n", dong));
        if (!dot.isEmpty()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("Đợt giảm giá đang chạy (giá đã giảm sẵn trên sản phẩm):\n").append(String.join("\n", dot));
        }
        return new TraLoi(sb.toString(), false, List.of("Vợt đang giảm giá", "Vợt dưới 3 triệu"));
    }

    /* ===================== Câu hỏi thường gặp ===================== */

    TraLoi cauHoiThuongGap(String t) {
        if (coMot(t, "dia chi", "o dau", "cua hang nam", "chi nhanh", "den xem", "showroom", "hotline", "so dien thoai cua hang", "lien he")) {
            return new TraLoi("Cửa hàng " + tenCuaHang + ": " + diaChi + ".\nGiờ mở cửa: " + gioMoCua + ".\nHotline: " + hotline + ".",
                    false, List.of("Giờ mở cửa"));
        }
        if (coMot(t, "gio mo cua", "may gio", "mo cua", "dong cua", "lam viec den")) {
            return new TraLoi("Cửa hàng mở cửa " + gioMoCua + ". Bạn có thể nhắn tin ở đây bất cứ lúc nào nhé.", false, List.of("Địa chỉ cửa hàng"));
        }
        if (coMot(t, "giao hang", " ship", "van chuyen", "bao lau nhan", "phi ship", "giao toi", "giao den")) {
            // Phí nói theo đúng cách hệ thống tính (phí giao hàng + ngưỡng miễn phí quản lý cài đặt), đơn vị giao là đơn vị ghi trên hóa đơn
            CaiDatVanChuyenService.CaiDat ship = caiDatVanChuyen.lay();
            // Chỉ nói điều có ở trang Chính sách (góp ý 22/11: không ghi số ngày giao, "kiểm tra hàng" mà cửa hàng không cam kết)
            return new TraLoi("Cửa hàng giao hàng qua " + BanHangService.DON_VI_VAN_CHUYEN + ":\n"
                    + (phiVanChuyen != null
                        ? "• Phí giao hàng tính theo quãng đường từ cửa hàng: " + tien(ship.phiGiaoHang()) + " cho "
                            + soGon(phiVanChuyen.kmCoBan()) + " km đầu, thêm " + tien(phiVanChuyen.phiMoiBuoc()) + " mỗi "
                            + soGon(phiVanChuyen.buocKm()) + " km tiếp theo (trang thanh toán hiện đúng số tiền theo địa chỉ của bạn)\n"
                        : "• Phí giao hàng: " + tien(ship.phiGiaoHang()) + " mỗi đơn\n")
                    + (ship.bat() ? "• Đơn có tiền hàng từ " + tien(ship.nguong()) + " được miễn phí vận chuyển\n" : "")
                    + "• Đổi người nhận, số điện thoại hoặc địa chỉ được 1 lần, trước khi cửa hàng giao đơn cho đơn vị vận chuyển\n"
                    + "• Đơn online có thể thanh toán khi nhận hàng (COD)", false, List.of("Khuyến mãi hôm nay", "Hủy / đổi đơn"));
        }
        // Đúng mục "Đặt hàng & hủy đơn" ở trang Chính sách: cửa hàng không có chính sách đổi trả / bảo hành riêng (góp ý 19/11, 22/11)
        if (coMot(t, "doi tra", "doi hang", "tra hang", "hoan tien", "bao hanh", "loi san pham", "bi loi", "huy don", "doi don", "doi san pham")) {
            return new TraLoi("Về hủy / đổi đơn hàng:\n"
                    + "• Đơn còn Chờ xác nhận: bạn tự hủy được trong \"Đơn hàng của tôi\"; muốn đổi sản phẩm thì nhờ nhân viên chỉnh giúp\n"
                    + "• Đơn đã xác nhận muốn hủy: liên hệ cửa hàng\n"
                    + "• Đơn đã chuyển khoản mà bị hủy: cửa hàng hoàn lại tiền và gửi email thông báo cho bạn\n"
                    + "Cần hỗ trợ, bạn bấm \"Gặp nhân viên\" và gửi mã đơn nhé.", false, List.of("Gặp nhân viên"));
        }
        if (coMot(t, "thanh toan", "chuyen khoan", " cod ", "tra gop", "the ngan hang", "vnpay", "momo", " qr ")) {
            return new TraLoi("Hình thức thanh toán:\n"
                    + "• Đặt online: thanh toán khi nhận hàng (COD), chuyển khoản VietQR (quét mã ở trang đặt hàng thành công, có 5 phút để quét, quá hạn chưa trả thì đơn tự hủy); chọn MoMo, VNPay cũng quét mã VietQR này\n"
                    + "• Mua tại cửa hàng: tiền mặt, chuyển khoản, hoặc kết hợp cả hai", false, GOI_Y_MAC_DINH);
        }
        if (coMot(t, "cang day", "cang cuoc", "dan vot", "bao nhieu kg", "may kg", "luc cang")) {
            return new TraLoi("Gợi ý mức căng dây:\n• Người mới chơi: 9 - 10 kg\n• Chơi phong trào: 10 - 11 kg\n• Chơi lâu năm / thi đấu: 11 - 13 kg\n"
                    + "Căng càng cao cầu đi càng chính xác nhưng cần lực tay tốt hơn.", false, List.of("Vợt cho người mới"));
        }
        return null;
    }

    /* ===================== Tìm sản phẩm ===================== */

    /** Bộ lọc đọc được từ câu hỏi. nhomDanhMuc là mã NhomDanhMuc (VOT, QUA_CAU...) hoặc "GIAY" (cửa hàng chưa bán giày). */
    record BoLoc(String thuongHieu, String nhomDanhMuc, String mauSac, String trongLuong, Long giaTu, Long giaDen, String diemCanBang,
                 Set<String> doCung, boolean dangGiam) {
        boolean coLoc() {
            return thuongHieu != null || nhomDanhMuc != null || mauSac != null || trongLuong != null || giaTu != null || giaDen != null
                    || diemCanBang != null || !doCung.isEmpty() || dangGiam;
        }
    }

    /** Từ chung / từ tiếng Việt hay gặp trong câu hỏi - không dùng để đoán tên sản phẩm. */
    private static final Set<String> TU_CHUNG = Set.of("vot", "cau", "long", "pro", "ao", "quan", "tui", "balo", "giay", "the", "thao",
            "tan", "cong", "thu", "phong", "nhe", "nang", "dau", "can", "bang", "gia", "duoi", "tren", "moi", "nguoi", "choi", "mau",
            "den", "trang", "do", "xanh", "hang", "con", "khong", "co", "mua", "ban", "re", "tot", "dep", "sale", "giam", "ma", "cho",
            "va", "voi", "nam", "nu", "size", "phu", "kien", "qua", "ong", "hop", "loai", "mem", "cung", "trung", "binh", "tre", "em",
            "toi", "minh", "shop", "nao", "gi", "bao", "nhieu", "tien", "chiec", "cai", "doi", "thanh", "danh", "tap", "de", "game");

    TraLoi timSanPham(String t) {
        return timSanPham(t, t);
    }

    TraLoi timSanPham(String cauHoiGoc, String t) {
        List<SanPhamChiTiet> ds = spctRepo.findAll().stream().filter(BanHangService::dangBan).toList();
        Set<String> thuongHieus = new LinkedHashSet<>();
        Set<String> mauSacs = new LinkedHashSet<>();
        Map<Integer, List<SanPhamChiTiet>> theoSp = new LinkedHashMap<>();
        for (SanPhamChiTiet c : ds) {
            if (c.getSanPham().getThuongHieu() != null) thuongHieus.add(c.getSanPham().getThuongHieu().getTen());
            if (c.getMauSac() != null && c.getMauSac().getTen() != null && !c.getMauSac().getTen().isBlank()) {
                mauSacs.add(c.getMauSac().getTen().trim());
            }
            theoSp.computeIfAbsent(c.getSanPham().getId(), k -> new ArrayList<>()).add(c);
        }
        BoLoc loc = docBoLoc(cauHoiGoc, t, thuongHieus, mauSacs);
        SapXep sapXep = docSapXep(t);
        boolean hoiSanPham = sapXep != null || coMot(t, " vot", "san pham", " mua ", " gia ", "con hang", "goi y", " tu van", "nen mua", "loai nao",
                "bao nhieu tien", "phu kien", " giay", " balo", " tui ", "qua cau", "ong cau", " ao ", " quan ");

        // Khách gõ tên mẫu (vd "astrox 99", "nanoflare 800"): khớp đúng 1 mẫu thì trả chi tiết, nhiều mẫu thì lọc theo tên
        Map<Integer, Integer> diemTen = new LinkedHashMap<>();
        int caoNhat = 0;
        for (List<SanPhamChiTiet> nhom : theoSp.values()) {
            SanPham sp = nhom.get(0).getSanPham();
            int d = diemTen(t, sp.getTenSanPham(), sp.getThuongHieu() == null ? null : sp.getThuongHieu().getTen());
            if (d > 0) diemTen.put(sp.getId(), d);
            caoNhat = Math.max(caoNhat, d);
        }
        Map<Long, Double> giam = giamGiaService.phanTramTheoBienThe(LocalDateTime.now(dongHo));
        final int max = caoNhat;
        List<Integer> trungNhat = diemTen.entrySet().stream().filter(e -> e.getValue() == max).map(Map.Entry::getKey).toList();
        Integer motMau = max >= 2 ? phanDinh(t, trungNhat, theoSp) : null;
        if (motMau != null) return chiTietSanPham(theoSp.get(motMau), giam, loc);
        if (!loc.coLoc() && !hoiSanPham && diemTen.isEmpty()) return null;

        List<GoiYSp> ketQua = new ArrayList<>();
        for (List<SanPhamChiTiet> nhom : theoSp.values()) {
            SanPham sp = nhom.get(0).getSanPham();
            if (!diemTen.isEmpty() && diemTen.getOrDefault(sp.getId(), 0) < max) continue;
            if (loc.thuongHieu() != null && (sp.getThuongHieu() == null || !loc.thuongHieu().equals(sp.getThuongHieu().getTen()))) continue;
            if (loc.nhomDanhMuc() != null && (sp.getDanhMuc() == null || !loc.nhomDanhMuc().equals(NhomDanhMuc.tuTen(sp.getDanhMuc().getTen())))) continue;
            if (loc.diemCanBang() != null && (sp.getDiemCanBang() == null
                    || !BanHangService.boDau(sp.getDiemCanBang().getTen()).equals(loc.diemCanBang()))) continue;
            if (!loc.doCung().isEmpty() && (sp.getDoCung() == null || !loc.doCung().contains(BanHangService.boDau(sp.getDoCung().getTen())))) continue;
            long min = Long.MAX_VALUE;
            long lon = 0;
            double ptMax = 0;
            int ton = 0;
            Set<String> phanLoai = new LinkedHashSet<>();
            for (SanPhamChiTiet c : nhom) {
                if (loc.mauSac() != null && !khopMau(loc.mauSac(), c.getMauSac())) continue;
                if (loc.trongLuong() != null && (c.getTrongLuong() == null
                        || !BanHangService.boDau(c.getTrongLuong().getTen()).startsWith(loc.trongLuong()))) continue;
                double pt = giam.getOrDefault(c.getId().longValue(), 0.0);
                long gia = PhieuApDung.giaSauDot(c.getGiaBan() == null ? 0 : c.getGiaBan(), pt);
                if (loc.giaTu() != null && gia < loc.giaTu()) continue;
                if (loc.giaDen() != null && gia > loc.giaDen()) continue;
                if (loc.dangGiam() && pt <= 0) continue;
                int sl = c.getSoLuongTon() == null ? 0 : c.getSoLuongTon();
                if (sl <= 0) continue;
                ton += sl;
                min = Math.min(min, gia);
                lon = Math.max(lon, gia);
                ptMax = Math.max(ptMax, pt);
                phanLoai.add(BanHangService.phanLoai(c));
            }
            if (ton == 0) continue;
            ketQua.add(new GoiYSp(sp, min, lon, ptMax, new ArrayList<>(phanLoai)));
        }
        if (ketQua.isEmpty()) {
            return new TraLoi("Hiện chưa có sản phẩm còn hàng phù hợp (" + moTaLoc(loc)
                    + "). Bạn thử nới khoảng giá hoặc hỏi hãng khác, hoặc bấm \"Gặp nhân viên\" để được tư vấn.", false, GOI_Y_MAC_DINH);
        }
        String cachXep;
        if (sapXep == SapXep.BAN_CHAY && hoaDonChiTietRepo != null) {
            Map<Integer, Long> daBan = soLuongDaBan();
            ketQua.sort(Comparator.<GoiYSp>comparingLong(g -> daBan.getOrDefault(g.sp().getId(), 0L)).reversed()
                    .thenComparingLong(GoiYSp::giaThapNhat));
            cachXep = "bán chạy nhất " + BAN_CHAY_SO_NGAY + " ngày qua";
        } else if (sapXep == SapXep.DAT) {
            ketQua.sort(Comparator.comparingLong(GoiYSp::giaCaoNhat).reversed());
            cachXep = "giá cao nhất";
        } else if (loc.dangGiam()) {
            ketQua.sort(Comparator.comparingDouble(GoiYSp::phanTram).reversed());
            cachXep = "giảm nhiều nhất";
        } else {
            ketQua.sort(Comparator.comparingLong(GoiYSp::giaThapNhat));
            cachXep = sapXep == SapXep.RE ? "giá thấp nhất" : "giá tốt nhất";
        }
        // Trả lời ngắn + THẺ sản phẩm (ảnh, tên, giá; bấm sang trang chi tiết) thay cho danh sách chữ dài
        StringBuilder sb = new StringBuilder();
        int soThe = Math.min(5, ketQua.size());
        sb.append(loc.coLoc() ? "Có " + ketQua.size() + " sản phẩm còn hàng phù hợp (" + moTaLoc(loc) + ")" : "Một số sản phẩm đang có tại cửa hàng");
        if (sapXep != null && ketQua.size() > 1) {
            sb.append(", xếp theo ").append(cachXep);
            sb.append(ketQua.size() > soThe ? ", mình gửi " + soThe + " mẫu đầu:" : ":");
        } else {
            sb.append(ketQua.size() > soThe ? ", mình gửi " + soThe + " mẫu " + cachXep + ":" : ":");
        }
        sb.append("\nBấm vào thẻ để xem chi tiết, hoặc gõ tên mẫu để mình tư vấn kỹ hơn.");
        List<Integer> the = ketQua.subList(0, soThe).stream().map(g -> g.sp().getId()).toList();
        Map<Integer, Long> giaThe = new LinkedHashMap<>();
        if (loc.coLoc()) ketQua.subList(0, soThe).forEach(g -> giaThe.put(g.sp().getId(), g.giaThapNhat()));
        return new TraLoi(sb.toString(), false, List.of("Khuyến mãi hôm nay", "Gặp nhân viên"), the, giaThe);
    }

    /** Một sản phẩm gợi ý: khoảng giá (sau đợt giảm) của các biến thể còn hàng khớp bộ lọc. */
    record GoiYSp(SanPham sp, long giaThapNhat, long giaCaoNhat, double phanTram, List<String> phanLoai) {
    }

    /** Cách xếp khách muốn: rẻ nhất, đắt / cao cấp nhất, bán chạy nhất. */
    enum SapXep { RE, DAT, BAN_CHAY }

    static SapXep docSapXep(String t) {
        if (coMot(t, "ban chay", "mua nhieu nhat", "hot nhat", "pho bien nhat", "nhieu nguoi mua", "ua chuong")) return SapXep.BAN_CHAY;
        if (coMot(t, "dat nhat", "cao cap nhat", "xin nhat", "gia cao nhat", "dat tien nhat")) return SapXep.DAT;
        if (coMot(t, "re nhat", "gia thap nhat", "gia re", "re tien", "binh dan", "tiet kiem")) return SapXep.RE;
        return null;
    }

    /** Số lượng đã bán theo sản phẩm trong 30 ngày (đơn hoàn thành), cùng cách tính với "Bán chạy nhất" ở trang chủ. */
    private Map<Integer, Long> soLuongDaBan() {
        LocalDateTime den = LocalDateTime.now(dongHo);
        Map<Integer, Long> kq = new java.util.HashMap<>();
        for (Map<String, Object> m : ThongKeService.sanPhamBanChay(
                hoaDonChiTietRepo.findByHoaDon_TrangThaiAndHoaDon_NgayTaoBetween(HoaDon.HOAN_THANH, den.minusDays(BAN_CHAY_SO_NGAY), den))) {
            if (m.get("idSanPham") instanceof Integer id && m.get("soLuong") instanceof Long sl) kq.put(id, sl);
        }
        return kq;
    }

    /* ===================== So sánh 2 mẫu ===================== */

    private static final Pattern TACH_SO_SANH = Pattern.compile("\\s(?:va|voi|vs|hay la|hay|hoac)\\s|,");

    /**
     * "so sánh Astrox 99 và Nanoflare 700", "astrox 99 hay nanoflare 700 tốt hơn": tìm từng mẫu theo tên trong CSDL, trả lời song song
     * (giá sau đợt, điểm cân bằng, độ cứng, trọng lượng, còn hàng) kèm thẻ của các mẫu. Không nhận ra đủ 2 mẫu thì để bước tìm sản phẩm lo.
     */
    TraLoi soSanh(String t) {
        boolean noiRo = coMot(t, " so sanh ", " vs ", " khac gi ", " khac nhau ");
        boolean hayHon = t.contains(" hay ") && coMot(t, " hon ", "nen mua", "nen chon", "nen lay");
        if (!noiRo && !hayHon) return null;
        Map<Integer, List<SanPhamChiTiet>> theoSp = nhomDangBan();
        List<Integer> chon = new ArrayList<>();
        for (String phan : TACH_SO_SANH.split(t.replaceFirst("^.*?so sanh ", " "))) {
            String p = " " + phan.trim() + " ";
            int caoNhat = 0;
            List<Integer> trung = new ArrayList<>();
            for (List<SanPhamChiTiet> nhom : theoSp.values()) {
                SanPham sp = nhom.get(0).getSanPham();
                int d = diemTen(p, sp.getTenSanPham(), sp.getThuongHieu() == null ? null : sp.getThuongHieu().getTen());
                if (d > caoNhat) {
                    caoNhat = d;
                    trung.clear();
                }
                if (d > 0 && d == caoNhat) trung.add(sp.getId());
            }
            Integer mot = phanDinh(p, trung, theoSp);
            if (mot != null && !chon.contains(mot)) chon.add(mot);
        }
        if (chon.size() < 2) {
            return noiRo ? new TraLoi("Bạn gõ tên 2 mẫu cần so sánh giúp mình nhé, vd: \"so sánh Astrox 99 và Nanoflare 700\".", false, GOI_Y_MAC_DINH)
                    : null;
        }
        if (chon.size() > 3) chon = chon.subList(0, 3);
        Map<Long, Double> giam = giamGiaService.phanTramTheoBienThe(LocalDateTime.now(dongHo));
        StringBuilder sb = new StringBuilder("So sánh ").append(chon.size()).append(" mẫu:\n");
        Set<String> canBang = new LinkedHashSet<>();
        Set<String> doCung = new LinkedHashSet<>();
        for (Integer id : chon) {
            List<SanPhamChiTiet> nhom = theoSp.get(id);
            SanPham sp = nhom.get(0).getSanPham();
            long min = Long.MAX_VALUE;
            long lon = 0;
            double ptMax = 0;
            int ton = 0;
            Set<String> trongLuong = new LinkedHashSet<>();
            for (SanPhamChiTiet c : nhom) {
                double pt = giam.getOrDefault(c.getId().longValue(), 0.0);
                long gia = PhieuApDung.giaSauDot(c.getGiaBan() == null ? 0 : c.getGiaBan(), pt);
                min = Math.min(min, gia);
                lon = Math.max(lon, gia);
                ptMax = Math.max(ptMax, pt);
                ton += c.getSoLuongTon() == null ? 0 : Math.max(0, c.getSoLuongTon());
                if (c.getTrongLuong() != null && !NhomDanhMuc.laKhongApDung(c.getTrongLuong().getTen())) trongLuong.add(c.getTrongLuong().getTen());
            }
            List<String> tt = new ArrayList<>();
            tt.add(min == lon ? tien(min) : tien(min) + " - " + tien(lon));
            if (ptMax > 0) tt.set(0, tt.get(0) + " (đang giảm đến " + phanTram(ptMax) + ")");
            if (sp.getDiemCanBang() != null && !NhomDanhMuc.laKhongApDung(sp.getDiemCanBang().getTen())) {
                String cb = sp.getDiemCanBang().getTen().toLowerCase(java.util.Locale.ROOT);
                tt.add(cb);
                canBang.add(BanHangService.boDau(cb));
            }
            if (sp.getDoCung() != null && !NhomDanhMuc.laKhongApDung(sp.getDoCung().getTen())) {
                String dc = sp.getDoCung().getTen().toLowerCase(java.util.Locale.ROOT);
                tt.add("thân " + dc);
                doCung.add(BanHangService.boDau(dc));
            }
            if (!trongLuong.isEmpty()) tt.add(String.join(" / ", trongLuong));
            tt.add(ton > 0 ? (ton <= 3 ? "chỉ còn " + ton : "còn hàng") : "hết hàng");
            sb.append("• ").append(sp.getTenSanPham()).append(": ").append(String.join(", ", tt)).append('\n');
        }
        // Gợi ý chọn theo đúng khác biệt giữa các mẫu (chỉ nói điều suy ra từ thông số, không bịa đánh giá)
        if (canBang.size() > 1) sb.append("Nặng đầu hợp đánh tấn công, đập cầu; nhẹ đầu hợp phòng thủ, phản tạt nhanh; cân bằng hợp chơi toàn diện.\n");
        if (doCung.size() > 1) sb.append("Thân dẻo dễ trợ lực, hợp người mới; thân cứng cầu đi chính xác hơn nhưng cần lực tay tốt.\n");
        sb.append("Bấm vào thẻ để xem chi tiết từng mẫu, cần tư vấn thêm thì bấm \"Gặp nhân viên\" nhé.");
        return new TraLoi(sb.toString(), false, List.of("Gặp nhân viên", "Khuyến mãi hôm nay"), List.copyOf(chon));
    }

    /**
     * Nhiều mẫu cùng điểm tên (vd "astrox 99 pro" khớp cả "Astrox 99 Pro" và "Astrox 99 Game 2025" vì "pro", "game" là từ chung):
     * mẫu có nhiều chữ trong tên (kể cả từ chung như pro / game, trừ "vợt cầu lông" và tên hãng) xuất hiện trong câu hơn thì thắng.
     * Vẫn hòa (vd chỉ gõ "astrox 99") thì null để liệt kê các mẫu cho khách chọn.
     */
    static Integer phanDinh(String t, List<Integer> trung, Map<Integer, List<SanPhamChiTiet>> theoSp) {
        if (trung.isEmpty()) return null;
        if (trung.size() == 1) return trung.get(0);
        Integer tot = null;
        int diemTot = -1;
        boolean hoa = false;
        for (Integer id : trung) {
            SanPham sp = theoSp.get(id).get(0).getSanPham();
            String hang = sp.getThuongHieu() == null ? "" : BanHangService.boDau(sp.getThuongHieu().getTen());
            int khop = 0;
            for (String x : new LinkedHashSet<>(List.of(BanHangService.boDau(sp.getTenSanPham()).split("[^a-z0-9]+")))) {
                if (x.isEmpty() || x.equals("vot") || x.equals("cau") || x.equals("long") || x.equals(hang)) continue;
                if (t.contains(" " + x + " ")) khop++;
            }
            if (khop > diemTot) {
                tot = id;
                diemTot = khop;
                hoa = false;
            } else if (khop == diemTot) {
                hoa = true;
            }
        }
        return hoa ? null : tot;
    }

    /** Biến thể đang bán, gom theo sản phẩm (giữ thứ tự CSDL). */
    private Map<Integer, List<SanPhamChiTiet>> nhomDangBan() {
        Map<Integer, List<SanPhamChiTiet>> theoSp = new LinkedHashMap<>();
        for (SanPhamChiTiet c : spctRepo.findAll()) {
            if (BanHangService.dangBan(c)) theoSp.computeIfAbsent(c.getSanPham().getId(), k -> new ArrayList<>()).add(c);
        }
        return theoSp;
    }

    private TraLoi chiTietSanPham(List<SanPhamChiTiet> nhom, Map<Long, Double> giam) {
        return chiTietSanPham(nhom, giam, null);
    }

    private TraLoi chiTietSanPham(List<SanPhamChiTiet> nhom, Map<Long, Double> giam, BoLoc loc) {
        SanPham sp = nhom.get(0).getSanPham();
        StringBuilder sb = new StringBuilder(sp.getTenSanPham());
        List<String> tt = new ArrayList<>();
        if (sp.getThuongHieu() != null) tt.add("hãng " + sp.getThuongHieu().getTen());
        if (sp.getDiemCanBang() != null && !NhomDanhMuc.laKhongApDung(sp.getDiemCanBang().getTen())) tt.add(sp.getDiemCanBang().getTen().toLowerCase(java.util.Locale.ROOT));
        if (sp.getDoCung() != null && !NhomDanhMuc.laKhongApDung(sp.getDoCung().getTen())) tt.add("thân " + sp.getDoCung().getTen().toLowerCase(java.util.Locale.ROOT));
        if (!tt.isEmpty()) sb.append(" (").append(String.join(", ", tt)).append(')');
        if (loc != null && loc.mauSac() != null) {
            boolean coMau = nhom.stream().anyMatch(c -> khopMau(loc.mauSac(), c.getMauSac()));
            if (!coMau) {
                sb.append(" - lưu ý mẫu này hiện chưa có ").append(moTaMau(loc.mauSac()));
            }
        }
        sb.append(":\n");
        boolean conHang = false;
        int dem = 0;
        for (SanPhamChiTiet c : nhom) {
            if (dem++ >= 8) {
                sb.append("• …và ").append(nhom.size() - 8).append(" phân loại khác\n");
                break;
            }
            double pt = giam.getOrDefault(c.getId().longValue(), 0.0);
            long goc = c.getGiaBan() == null ? 0 : c.getGiaBan();
            long gia = PhieuApDung.giaSauDot(goc, pt);
            int ton = c.getSoLuongTon() == null ? 0 : c.getSoLuongTon();
            conHang |= ton > 0;
            String pl = BanHangService.phanLoai(c);
            sb.append("• ").append(pl.isBlank() ? c.getMaSpct() : pl).append(": ").append(tien(gia));
            if (pt > 0) sb.append(" (giảm ").append(phanTram(pt)).append(" từ ").append(tien(goc)).append(')');
            sb.append(ton > 0 ? (ton <= 3 ? " - chỉ còn " + ton : " - còn hàng") : " - hết hàng").append('\n');
        }
        if (sp.getMoTa() != null && !sp.getMoTa().isBlank()) {
            String moTa = sp.getMoTa().trim();
            sb.append(moTa.length() > 300 ? moTa.substring(0, 300) + "…" : moTa).append('\n');
        }
        sb.append(conHang ? "Bấm vào thẻ để xem và đặt mẫu này, cần tư vấn thêm thì bấm \"Gặp nhân viên\" nhé."
                : "Mẫu này đang tạm hết hàng, bạn để lại lời nhắn cho nhân viên nhé.");
        return new TraLoi(sb.toString(), false, List.of("Gặp nhân viên", "Khuyến mãi hôm nay"), List.of(sp.getId()));
    }

    /**
     * Điểm khớp tên sản phẩm: mỗi từ đặc trưng của tên (bỏ từ chung, tên hãng, trọng lượng 4U, chu vi G5) có trong câu được
     * 1 điểm, từ có chữ số (99, 800) được 2 điểm.
     */
    static int diemTen(String t, String tenSanPham, String thuongHieu) {
        String hang = thuongHieu == null ? "" : BanHangService.boDau(thuongHieu);
        int diem = 0;
        Set<String> daTinh = new LinkedHashSet<>();
        String[] tuCau = t.trim().split(" ");
        for (String tu : BanHangService.boDau(tenSanPham).split("[^a-z0-9]+")) {
            if (tu.length() < 2 || TU_CHUNG.contains(tu) || tu.equals(hang) || tu.matches("\\d?u|g\\d") || !daTinh.add(tu)) continue;
            if (t.contains(" " + tu + " ")) diem += tu.chars().anyMatch(Character::isDigit) ? 2 : 1;
            else if (gonGanDung(tuCau, tu)) diem += 1; // gõ sai 1 chữ: "astrok", "nanoflar", "thruter"
        }
        return diem;
    }

    /** Có từ nào trong câu gõ gần đúng {@code tu} (chỉ chữ, từ 5 ký tự, sai đúng 1 chữ: thiếu / thừa / khác 1 chữ) không. */
    static boolean gonGanDung(String[] tuCau, String tu) {
        if (tu.length() < 5 || !tu.chars().allMatch(Character::isLetter)) return false;
        for (String x : tuCau) {
            if (x.length() >= 4 && !TU_CHUNG.contains(x) && x.chars().allMatch(Character::isLetter) && lechMotChu(x, tu)) return true;
        }
        return false;
    }

    /** a và b khác nhau đúng 1 chữ (đổi, thêm hoặc bớt 1 ký tự). */
    static boolean lechMotChu(String a, String b) {
        if (a.equals(b) || Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0;
        int j = 0;
        boolean daLech = false;
        while (i < a.length() && j < b.length()) {
            if (a.charAt(i) == b.charAt(j)) {
                i++;
                j++;
                continue;
            }
            if (daLech) return false;
            daLech = true;
            if (a.length() > b.length()) i++;
            else if (a.length() < b.length()) j++;
            else {
                i++;
                j++;
            }
        }
        return true;
    }

    static BoLoc docBoLoc(String t, Set<String> thuongHieus) {
        return docBoLoc(t, t, thuongHieus, Set.of());
    }

    static BoLoc docBoLoc(String cauHoiGoc, String t, Set<String> thuongHieus, Set<String> mauSacs) {
        String hang = null;
        String khongCach = t.replace(" ", "").replace("-", "");
        String[] tuCau = t.trim().split(" ");
        for (String th : thuongHieus) {
            String k = BanHangService.boDau(th);
            if (!k.isEmpty() && t.contains(" " + k + " ")) {
                hang = th;
                break;
            }
        }
        // Gõ tách / dính / sai 1 chữ tên hãng: "li ning", "li-ning" -> Lining; "yonec", "victo" -> Yonex, Victor
        if (hang == null) {
            for (String th : thuongHieus) {
                String k = BanHangService.boDau(th).replaceAll("[^a-z0-9]", "");
                if (k.length() >= 5 && (khongCach.contains(k) && !t.contains(" " + k) || gonGanDung(tuCau, k))) {
                    hang = th;
                    break;
                }
            }
        }
        String nhom = null;
        if (coMot(t, "qua cau", "ong cau", "hop cau")) nhom = NhomDanhMuc.QUA_CAU;
        else if (coMot(t, " vot")) nhom = NhomDanhMuc.VOT;
        else if (coMot(t, " giay ")) nhom = "GIAY";
        else if (coMot(t, " balo", " tui ", "bao vot")) nhom = NhomDanhMuc.TUI_BALO;
        else if (coMot(t, " ao ", " quan ", "quan ao")) nhom = NhomDanhMuc.QUAN_AO;
        else if (coMot(t, "phu kien", "quan can", " cuoc ", "bang chan", "bang co tay")) nhom = NhomDanhMuc.PHU_KIEN;
        String mau = docMauSac(cauHoiGoc, t, mauSacs);
        Matcher mu = Pattern.compile("(?<![a-z0-9])([2-6])\\s?u(?![a-z0-9])").matcher(t);
        String tl = mu.find() ? mu.group(1) + "u" : null;
        String dcb = null;
        if (coMot(t, "tan cong", "dap cau", "dap manh", "nang dau", "danh cong", "smash")) dcb = "nang dau";
        else if (coMot(t, "phong thu", "nhe dau", "toc do", "phan tac", "danh doi", "chan cau", "danh doi")) dcb = "nhe dau";
        else if (coMot(t, "can bang", "toan dien", "cong thu")) dcb = "can bang";
        Set<String> doCung = new LinkedHashSet<>();
        if (coMot(t, "nguoi moi", "moi choi", "moi tap", "nhap mon", "luc tay yeu", "de choi", "tre em", "nu choi")) {
            doCung.add("mem");
            doCung.add("trung binh");
        } else if (coMot(t, "cung tay", "luc tay tot", "luc tay khoe", "chuyen nghiep", "thi dau")) {
            doCung.add("cung");
            doCung.add("rat cung");
        }
        long[] gia = khoangGia(t);
        boolean dangGiam = coMot(t, "dang giam", "giam gia", " sale ", "khuyen mai");
        return new BoLoc(hang, nhom, mau, tl, gia == null ? null : gia[0], gia == null || gia[1] == Long.MAX_VALUE ? null : gia[1],
                dcb, doCung, dangGiam);
    }

    static String docMauSac(String cauHoiGoc, String t, Set<String> mauSacsCoSan) {
        String goc = cauHoiGoc == null ? "" : cauHoiGoc.toLowerCase(java.util.Locale.ROOT);
        // 1. Màu ghép 2 từ xanh trước để không bị "xanh" nuốt
        if (coMot(t, "xanh duong", "xanh lam", "xanh bien", "xanh nuoc bien", "xanh da troi", "navy")) return "xanh duong";
        if (coMot(t, "xanh la", "xanh luc", "xanh la cay", "xanh cay", "xanh chuoi")) return "xanh la";
        if (coMot(t, "xanh ngoc")) return "xanh ngoc";
        if (coMot(t, "xanh reu")) return "xanh reu";

        // 2. Màu đơn có từ khóa rõ ràng hoặc gõ có dấu
        if (goc.contains("đen") && !goc.contains("đến")) return "den";
        if (goc.contains("trắng")) return "trang";
        if (goc.contains("đỏ")) return "do";
        if (goc.contains("vàng")) return "vang";
        if (goc.contains("hồng")) return "hong";
        if (goc.contains("tím")) return "tim";
        if (goc.contains("xám")) return "xam";
        if (goc.contains("nâu")) return "nau";

        // 3. Cụm "màu ..." hoặc "vợt ..."
        if (coMot(t, "mau den", "vot den", "sac den", "tong den", "den nham", "den bong")) return "den";
        if (coMot(t, "mau trang", "vot trang", "sac trang", "tong trang")) return "trang";
        if (coMot(t, "mau do", "vot do", "sac do", "tong do")) return "do";
        if (coMot(t, "mau vang", "vot vang", "sac vang", "tong vang")) return "vang";
        if (coMot(t, "mau cam", "vot cam", "sac cam", "tong cam")) return "cam";
        if (coMot(t, "mau hong", "vot hong", "sac hong", "tong hong")) return "hong";
        if (coMot(t, "mau tim", "vot tim", "sac tim", "tong tim", "tim than")) return "tim";
        if (coMot(t, "mau xam", "mau ghi", "vot xam", "vot ghi", " xam ", " ghi ")) return "xam";
        if (coMot(t, "mau nau", "vot nau")) return "nau";
        if (coMot(t, "mau xanh", "vot xanh", "sac xanh", "tong xanh")) return "xanh";

        // 4. Từ đơn không dấu nhưng đúng ngữ cảnh màu
        if (t.contains(" xanh ") && !coMot(t, "xanh xao")) return "xanh";
        if (t.contains(" vang ") && !coMot(t, "vang mat", "vang bong")) return "vang";
        if (t.contains(" cam ") && !coMot(t, "cam on", "cam ket", "tinh cam", "cam giac", "cam xuc", "cam tay", "can cam")) return "cam";
        if (t.contains(" hong ") && !coMot(t, "bi hong", "hong hoc", "hu hong")) return "hong";
        if (t.contains(" tim ") && !coMot(t, "tim vot", "tim kiem", "tim giup", "tim ho", "tim cho", "tim hang", "tim cay", "tim mau", "tra cuu")) return "tim";
        if (t.contains(" trang ") && !coMot(t, "trang chu", "trang web", "trang thai", "tinh trang", "trang ca nhan", "trang bi", "thoi trang")) return "trang";
        if (t.contains(" do ") && !coMot(t, "do loi", "ly do", "do nha", "do vo", "toc do", "trinh do", "che do", "muc do", "do dac", "do choi", "do dung")) return "do";

        if (t.contains(" den ")) {
            boolean laGioiTu = Pattern.compile("\\b(?:tu|khoang|tam|gia)\\s+\\S+\\s+den\\b").matcher(t).find()
                    || Pattern.compile("\\bden\\s+\\d").matcher(t).find()
                    || coMot(t, "den xem", "den cua hang", "giao den", "ship den", "gui den", "toi den", "den noi", "den ngay", "den gio");
            if (!laGioiTu) return "den";
        }

        // 5. Quét danh sách màu có sẵn ở cửa hàng (vd màu tùy chỉnh)
        if (mauSacsCoSan != null) {
            for (String ms : mauSacsCoSan) {
                String slug = BanHangService.boDau(ms).toLowerCase(java.util.Locale.ROOT).trim();
                if (!slug.isEmpty() && !TU_CHUNG.contains(slug) && t.contains(" " + slug + " ")) {
                    return slug;
                }
            }
        }
        return null;
    }

    static boolean khopMau(String mauLoc, MauSac mauSac) {
        if (mauLoc == null) return true;
        if (mauSac == null || mauSac.getTen() == null || mauSac.getTen().isBlank()) return false;
        String ten = BanHangService.boDau(mauSac.getTen()).toLowerCase(java.util.Locale.ROOT).trim();
        return switch (mauLoc) {
            case "xanh duong" -> (ten.contains("xanh duong") || ten.contains("xanh lam") || ten.contains("xanh bien")
                    || ten.contains("navy") || ten.equals("xanh")) && !ten.contains("xanh la") && !ten.contains("xanh luc")
                    && !ten.contains("xanh chuoi") && !ten.contains("xanh ngoc");
            case "xanh la" -> ten.contains("xanh la") || ten.contains("xanh luc") || ten.contains("xanh chuoi") || ten.contains("xanh cay");
            case "xanh ngoc" -> ten.contains("xanh ngoc");
            case "xanh reu" -> ten.contains("xanh reu");
            case "xanh" -> ten.contains("xanh");
            case "den" -> ten.contains("den");
            case "trang" -> ten.contains("trang");
            case "do" -> ten.contains("do");
            case "vang" -> ten.contains("vang");
            case "cam" -> ten.contains("cam");
            case "hong" -> ten.contains("hong");
            case "tim" -> ten.contains("tim");
            case "xam" -> ten.contains("xam") || ten.contains("ghi");
            case "nau" -> ten.contains("nau");
            default -> ten.contains(mauLoc);
        };
    }

    static String moTaMau(String mau) {
        if (mau == null) return "";
        return switch (mau) {
            case "xanh duong" -> "màu xanh dương";
            case "xanh la" -> "màu xanh lá";
            case "xanh ngoc" -> "màu xanh ngọc";
            case "xanh reu" -> "màu xanh rêu";
            case "xanh" -> "màu xanh";
            case "den" -> "màu đen";
            case "trang" -> "màu trắng";
            case "do" -> "màu đỏ";
            case "vang" -> "màu vàng";
            case "cam" -> "màu cam";
            case "hong" -> "màu hồng";
            case "tim" -> "màu tím";
            case "xam" -> "màu xám";
            case "nau" -> "màu nâu";
            default -> "màu " + mau;
        };
    }

    /** Một số tiền: số (1.5 / 1,5 / 2.000.000) + đơn vị (triệu, tr, k, nghìn, đồng) + phần lẻ kiểu "1tr5". */
    private static final String SO = "(\\d+(?:[.,]\\d+)*)\\s*(?:(trieu|tr|m|k|nghin|ngan|dong|vnd)(\\d)?\\b)?(?![a-z0-9])";
    private static final Pattern GIA_KHOANG = Pattern.compile("(?:\\btu\\s+)?" + SO + "\\s*(?:-|den|toi)\\s*" + SO);
    private static final Pattern GIA_DUOI = Pattern.compile("\\b(?:duoi|nho hon|it hon|toi da|khong qua|re hon|khong vuot qua)\\s+" + SO);
    private static final Pattern GIA_TREN = Pattern.compile("\\b(?:tren|lon hon|hon|tu)\\s+" + SO);
    /** "3 triệu (đồng) trở xuống / đổ lại / trở lại" = tối đa 3 triệu; "3 triệu (đồng) trở lên / đổ lên" = từ 3 triệu. */
    private static final Pattern GIA_TRO_XUONG = Pattern.compile("(?<![a-z0-9])" + SO + "\\s*(?:dong\\s+|vnd\\s+)?(?:tro|do)\\s+(?:xuong|lai)\\b");
    private static final Pattern GIA_TRO_LEN = Pattern.compile("(?<![a-z0-9])" + SO + "\\s*(?:dong\\s+|vnd\\s+)?(?:tro|do)\\s+len\\b");
    private static final Pattern GIA_TAM = Pattern.compile("\\b(?:khoang|tam|gan|chung|gia)\\s+" + SO);
    private static final Pattern GIA_CO_DON_VI = Pattern.compile("(?<![a-z0-9])" + SO);

    /**
     * Khoảng giá trong câu: { từ, đến } (đồng, "đến" = Long.MAX_VALUE nếu không giới hạn); không có thì null.
     * "dưới 2 triệu", "từ 1tr5 đến 3tr", "1-2 triệu", "trên 3 triệu", "khoảng 2 triệu" (±20%), "vợt 2 triệu" (±20%).
     */
    static long[] khoangGia(String t) {
        Matcher m = GIA_KHOANG.matcher(t);
        while (m.find()) {
            String dv2 = m.group(5);
            String dv1 = m.group(2) == null ? dv2 : m.group(2);
            if (dv1 == null && dv2 == null) continue; // "4 - 5" không có đơn vị: không chắc là giá
            Long a = docTien(m.group(1), dv1, m.group(3));
            Long b = docTien(m.group(4), dv2, m.group(6));
            if (a != null && b != null) return new long[] {Math.min(a, b), Math.max(a, b)};
        }
        // "vợt giá 3 triệu đồng trở xuống" phải là tối đa 3 triệu, không phải khoảng 3 triệu ±20%
        m = GIA_TRO_XUONG.matcher(t);
        if (m.find()) {
            Long a = docTien(m.group(1), m.group(2), m.group(3));
            if (a != null) return new long[] {0, a};
        }
        m = GIA_TRO_LEN.matcher(t);
        if (m.find()) {
            Long a = docTien(m.group(1), m.group(2), m.group(3));
            if (a != null) return new long[] {a, Long.MAX_VALUE};
        }
        m = GIA_DUOI.matcher(t);
        if (m.find()) {
            Long a = docTien(m.group(1), m.group(2), m.group(3));
            if (a != null) return new long[] {0, a};
        }
        m = GIA_TREN.matcher(t);
        if (m.find()) {
            Long a = docTien(m.group(1), m.group(2), m.group(3));
            if (a != null) return new long[] {a, Long.MAX_VALUE};
        }
        m = GIA_TAM.matcher(t);
        if (m.find()) {
            Long a = docTien(m.group(1), m.group(2), m.group(3));
            if (a != null) return new long[] {Math.round(a * 0.8), Math.round(a * 1.2)};
        }
        m = GIA_CO_DON_VI.matcher(t);
        while (m.find()) {
            if (m.group(2) == null || m.group(2).equals("m")) continue; // số trơn (vd "2 cây") không phải giá
            Long a = docTien(m.group(1), m.group(2), m.group(3));
            if (a != null) return new long[] {Math.round(a * 0.8), Math.round(a * 1.2)};
        }
        return null;
    }

    /** "2" + "trieu" -> 2.000.000; "1" + "tr" + "5" -> 1.500.000; "500" + "k" -> 500.000; "2" (không đơn vị, nhỏ) -> 2 triệu. */
    static Long docTien(String so, String donVi, String le) {
        if (so == null) return null;
        double v;
        try {
            String s = so;
            if (s.matches("\\d{1,3}([.,]\\d{3})+")) s = s.replaceAll("[.,]", ""); // 2.000.000 / 1,500
            else if (s.matches("\\d+[.,]\\d+")) s = s.replace(',', '.');           // 1,5 -> 1.5
            else if (!s.matches("\\d+")) return null;
            v = Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
        String dv = donVi == null ? "" : donVi;
        switch (dv) {
            case "trieu", "tr", "m" -> {
                if (le != null && !so.contains(".") && !so.contains(",")) v += Integer.parseInt(le) / 10.0; // 1tr5
                return Math.round(v * 1_000_000);
            }
            case "k", "nghin", "ngan" -> {
                return Math.round(v * 1_000);
            }
            case "dong", "vnd" -> {
                return Math.round(v);
            }
            default -> {
                if (v < 100) return Math.round(v * 1_000_000); // "dưới 2" hiểu là 2 triệu
                if (v < 100_000) return Math.round(v * 1_000);  // "dưới 500" hiểu là 500 nghìn
                return Math.round(v);
            }
        }
    }

    private static String moTaLoc(BoLoc l) {
        List<String> p = new ArrayList<>();
        if (l.nhomDanhMuc() != null) {
            p.add(switch (l.nhomDanhMuc()) {
                case NhomDanhMuc.VOT -> "vợt";
                case NhomDanhMuc.QUA_CAU -> "quả cầu";
                case "GIAY" -> "giày";
                case NhomDanhMuc.TUI_BALO -> "túi / balo";
                case NhomDanhMuc.QUAN_AO -> "quần áo";
                default -> "phụ kiện";
            });
        }
        if (l.thuongHieu() != null) p.add("hãng " + l.thuongHieu());
        if (l.mauSac() != null) p.add(moTaMau(l.mauSac()));
        if (l.trongLuong() != null) p.add(l.trongLuong().toUpperCase(java.util.Locale.ROOT));
        if (l.diemCanBang() != null) {
            p.add(switch (l.diemCanBang()) {
                case "nang dau" -> "nặng đầu (tấn công)";
                case "nhe dau" -> "nhẹ đầu (phòng thủ, tốc độ)";
                default -> "cân bằng";
            });
        }
        if (l.doCung().contains("mem")) p.add("thân dẻo, dễ chơi");
        else if (!l.doCung().isEmpty()) p.add("thân cứng");
        if (l.giaTu() != null && l.giaDen() != null && l.giaTu() > 0) p.add("giá " + tien(l.giaTu()) + " - " + tien(l.giaDen()));
        else if (l.giaDen() != null) p.add("giá dưới " + tien(l.giaDen()));
        else if (l.giaTu() != null && l.giaTu() > 0) p.add("giá từ " + tien(l.giaTu()));
        if (l.dangGiam()) p.add("đang giảm giá");
        return p.isEmpty() ? "yêu cầu của bạn" : String.join(", ", p);
    }

    /* ===================== Hàm phụ ===================== */

    static boolean coMot(String t, String... tu) {
        for (String x : tu) if (t.contains(x)) return true;
        return false;
    }

    /** 10.0 -> "10%", 12.5 -> "12,5%". */
    static String phanTram(double pt) {
        long x10 = Math.round(pt * 10);
        return (x10 % 10 == 0 ? String.valueOf(x10 / 10) : (x10 / 10) + "," + (x10 % 10)) + "%";
    }

    /** 10.0 -> "10", 12.5 -> "12.5" */
    private static String soGon(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static String tien(long v) {
        return GiaoCaService.dinhDangTien(BigDecimal.valueOf(v));
    }

    private static TraLoi cat(TraLoi tl) {
        if (tl.noiDung().length() <= DO_DAI_TOI_DA) return tl;
        return new TraLoi(tl.noiDung().substring(0, DO_DAI_TOI_DA) + "…", tl.chuyenNhanVien(), tl.goiY(), tl.sanPham(), tl.giaThe());
    }
}
