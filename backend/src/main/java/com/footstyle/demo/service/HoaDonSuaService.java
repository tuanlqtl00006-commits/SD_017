package com.footstyle.demo.service;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.HoaDonChiTiet;
import com.footstyle.demo.entity.LichSuHoaDon;
import com.footstyle.demo.entity.LichSuThanhToan;
import com.footstyle.demo.entity.PhieuGiamGia;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.exception.LoiForm;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.LichSuHoaDonRepository;
import com.footstyle.demo.repository.LichSuThanhToanRepository;
import com.footstyle.demo.repository.NhanVienRepository;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sửa đơn online: khách KHÔNG tự sửa đơn; nhân viên gọi xác nhận rồi sửa giúp, mỗi đơn chỉ sửa MỘT lần,
 * và chỉ khi đơn giao hàng còn "Chờ xác nhận" (chưa trừ kho).
 *  2. Sửa người nhận / địa chỉ -> tính lại phí giao hàng, chênh lệch thành HOÀN PHÍ (trả lại khách) hoặc PHỤ PHÍ (khách trả thêm).
 *  3. Thêm / sửa / xóa sản phẩm -> tính lại tiền hàng, phiếu giảm giá, phí ship -> hoàn phí / phụ phí.
 *  4. Thêm lại cùng sản phẩm mà giá đã đổi (đợt giảm giá) -> DÒNG MỚI theo giá mới; dòng cũ giữ giá lúc khách đặt.
 *  (1. Hủy đơn đã trả trước -> hoàn phí: HoaDonService.doiTrangThai.)
 * Hoàn phí ghi vào lich_su_thanh_toan với số tiền ÂM; phụ phí thu khi giao hàng (bước Hoàn thành ghi phần còn lại).
 */
@Service
@RequiredArgsConstructor
public class HoaDonSuaService {

    public static final String HANH_DONG_SUA = "Chỉnh sửa đơn hàng";
    /** Ghi vào lịch sử khi đơn online tạm hết hàng và đã gửi thư chăm sóc khách (đơn không bị hủy). */
    public static final String HANH_DONG_BAO_HET_HANG = "Báo hết hàng cho khách";
    /** Đơn online khách chọn chuyển khoản (id phương thức 2 - "Chuyển khoản ngân hàng"). */
    public static final Integer CHUYEN_KHOAN_ONLINE = 2;

    /** Kiểm tra xem phương thức thanh toán có phải hình thức trực tuyến / chuyển khoản / quét mã (VietQR, MoMo, VNPay) hay không. */
    public static boolean laChuyenKhoanOnline(Integer id) {
        return id != null && id != 1 && id != 3 && id != 5;
    }
    static final int SO_LUONG_TOI_DA = 999;

    private final HoaDonRepository hoaDonRepo;
    private final HoaDonChiTietRepository chiTietRepo;
    private final SanPhamChiTietRepository spctRepo;
    private final LichSuHoaDonRepository lichSuRepo;
    private final LichSuThanhToanRepository thanhToanRepo;
    private final GiamGiaApDungService giamGiaService;
    private final HoaDonService hoaDonService;

    private MailService mailService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMailService(MailService mailService) {
        this.mailService = mailService;
    }

    /** Cài đặt miễn phí vận chuyển theo giá trị đơn. Nạp bằng setter để không đổi hàm khởi tạo của lớp; chưa nạp (test) thì coi như đang tắt. */
    private CaiDatVanChuyenService caiDatVanChuyen = CaiDatVanChuyenService.trongBoNho(false, Long.MAX_VALUE);

    @org.springframework.beans.factory.annotation.Autowired
    public void setCaiDatVanChuyen(CaiDatVanChuyenService caiDatVanChuyen) {
        this.caiDatVanChuyen = caiDatVanChuyen;
    }

    /** Phí theo quãng đường (API bản đồ). Chưa nạp (test dựng tay) thì tính theo bảng phí tỉnh. */
    private PhiVanChuyenService phiVanChuyen;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPhiVanChuyen(PhiVanChuyenService phiVanChuyen) {
        this.phiVanChuyen = phiVanChuyen;
    }

    private NhanVienRepository nhanVienRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNhanVienRepo(NhanVienRepository nhanVienRepo) {
        this.nhanVienRepo = nhanVienRepo;
    }

    private void ganNhanVienXuLy(HoaDon hd, NguoiDung nd) {
        if (hd.getNhanVien() == null && nhanVienRepo != null && nd != null && nd.id() != null) {
            nhanVienRepo.findById(nd.id()).ifPresent(hd::setNhanVien);
        }
    }

    private Clock dongHo = Clock.systemDefaultZone();

    void datDongHo(Clock dongHo) {
        this.dongHo = dongHo;
    }

    private LocalDateTime bayGio() {
        return LocalDateTime.now(dongHo).truncatedTo(ChronoUnit.SECONDS);
    }

    /** Một dòng sau khi sửa: idChiTiet = dòng đang có (null = thêm mới), idBienThe, soLuong. */
    public record DongSua(Integer idChiTiet, Integer idBienThe, Integer soLuong) {
    }

    public record SuaDonRequest(String hoTenNguoiNhan, String sdtNguoiNhan, String diaChiGiaoHang, List<DongSua> items, String lyDo) {
    }

    public record XacNhanThanhToanRequest(String maGiaoDich) {
    }

    /** Trả hàng / hoàn tiền sau khi đơn đã giao hoặc đã hoàn thành (Kịch bản C). */
    public record HoanTienSauGiaoRequest(
            BigDecimal soTienHoan,
            Integer idPhuongThucHoan,
            String maGiaoDich,
            Boolean hoanTonKho,
            String lyDo) {
    }

    @Transactional
    public Map<String, Object> suaDon(Integer id, SuaDonRequest req) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon()) || !Integer.valueOf(HoaDon.CHO_XAC_NHAN).equals(hd.getTrangThai())) {
            throw ApiException.conflict("Chỉ sửa được đơn giao hàng đang \"Chờ xác nhận\".");
        }
        List<LichSuHoaDon> lichSu = lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId());
        if (lichSu.stream().anyMatch(l -> HANH_DONG_SUA.equals(l.getHanhDong()))) {
            throw new ApiException(HttpStatus.CONFLICT, "Đơn " + hd.getMaHoaDon() + " đã được chỉnh sửa 1 lần, không sửa thêm được.", "DA_SUA_DON", null);
        }
        if (req == null) throw ApiException.badRequest("Thiếu thông tin chỉnh sửa.");

        // 1. Người nhận
        LoiForm loi = new LoiForm();
        String hoTen = gon(req.hoTenNguoiNhan());
        String sdt = req.sdtNguoiNhan() == null ? "" : req.sdtNguoiNhan().trim().replaceAll("[\\s.-]", "");
        String diaChi = gon(req.diaChiGiaoHang());
        if (hoTen.isEmpty()) loi.them("hoTenNguoiNhan", "Vui lòng nhập tên người nhận.");
        else if (hoTen.length() > 255) loi.them("hoTenNguoiNhan", "Tên người nhận tối đa 255 ký tự.");
        if (!sdt.matches("0[35789]\\d{8}")) loi.them("sdtNguoiNhan", "Số điện thoại gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09.");
        if (diaChi.length() < 10) loi.them("diaChiGiaoHang", "Địa chỉ quá ngắn, hãy ghi rõ số nhà, đường, phường/xã, tỉnh/thành.");
        else if (diaChi.length() > 500) loi.them("diaChiGiaoHang", "Địa chỉ tối đa 500 ký tự.");
        String lyDo = gon(req.lyDo());
        if (lyDo.isEmpty()) loi.them("lyDo", "Vui lòng ghi lý do chỉnh sửa (vd: khách gọi đổi địa chỉ).");
        else if (lyDo.length() > 500) loi.them("lyDo", "Lý do tối đa 500 ký tự.");
        if (req.items() == null || req.items().isEmpty()) loi.them("items", "Đơn phải còn ít nhất 1 sản phẩm. Muốn bỏ hết thì hủy đơn.");
        loi.nemNeuCoLoi();

        // 2. Sản phẩm
        LocalDateTime luc = bayGio();
        Map<Long, Double> phanTram = giamGiaService.phanTramTheoBienThe(luc);
        List<HoaDonChiTiet> cu = chiTietRepo.findByHoaDon_IdOrderByIdAsc(hd.getId());
        Map<Integer, HoaDonChiTiet> theoId = new HashMap<>();
        for (HoaDonChiTiet ct : cu) theoId.put(ct.getId(), ct);

        // Requirement 3: Không cho phép chỉnh sửa số lượng sản phẩm trên đơn online
        boolean thayDoiSoLuong = req.items().size() != cu.size() || req.items().stream().anyMatch(d -> {
            if (d == null || d.idChiTiet() == null || d.soLuong() == null) return true;
            HoaDonChiTiet ctCu = theoId.get(d.idChiTiet());
            return ctCu == null || !d.soLuong().equals(ctCu.getSoLuong());
        });
        if (thayDoiSoLuong) {
            throw ApiException.badRequest("Không cho phép chỉnh sửa số lượng sản phẩm trên đơn online.");
        }
        Map<Integer, Integer> giuLai = new LinkedHashMap<>(); // id dòng cũ -> số lượng mới
        Map<String, int[]> them = new LinkedHashMap<>(); // "idBienThe@gia" -> [idBienThe, soLuong]
        Map<Integer, Integer> canTheoBienThe = new HashMap<>();
        List<String> moTa = new ArrayList<>();
        for (DongSua d : req.items()) {
            int sl = d == null || d.soLuong() == null ? 0 : d.soLuong();
            if (sl < 1 || sl > SO_LUONG_TOI_DA) throw ApiException.badRequest("Số lượng mỗi sản phẩm từ 1 đến " + SO_LUONG_TOI_DA + ".");
            if (d.idChiTiet() != null) {
                HoaDonChiTiet ct = theoId.get(d.idChiTiet());
                if (ct == null) throw ApiException.badRequest("Dòng sản phẩm không thuộc hóa đơn này. Hãy tải lại trang.");
                giuLai.merge(ct.getId(), sl, Integer::sum);
                canTheoBienThe.merge(ct.getSanPhamChiTiet().getId(), sl, Integer::sum);
                continue;
            }
            SanPhamChiTiet c = spctRepo.findById(d.idBienThe() == null ? -1 : d.idBienThe())
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy sản phẩm cần thêm."));
            if (!BanHangService.dangBan(c)) throw ApiException.conflict("Sản phẩm " + c.getMaSpct() + " đang ngừng bán.");
            long gia = PhieuApDung.giaSauDot(c.getGiaBan() == null ? 0 : c.getGiaBan(), phanTram.getOrDefault(c.getId().longValue(), 0.0));
            // Cùng biến thể, cùng giá với dòng đang có thì cộng vào dòng đó; giá đã khác thì thành dòng mới
            HoaDonChiTiet cungGia = cu.stream().filter(x -> x.getSanPhamChiTiet().getId().equals(c.getId())
                    && x.getDonGia() != null && x.getDonGia().longValue() == gia && giuLai.containsKey(x.getId())).findFirst().orElse(null);
            if (cungGia != null) giuLai.merge(cungGia.getId(), sl, Integer::sum);
            else them.computeIfAbsent(c.getId() + "@" + gia, k -> new int[] {c.getId(), 0})[1] += sl;
            canTheoBienThe.merge(c.getId(), sl, Integer::sum);
        }
        // Đơn chưa xác nhận nên chưa trừ kho: chỉ cần kho còn đủ cho số lượng mới
        for (Map.Entry<Integer, Integer> e : canTheoBienThe.entrySet()) {
            SanPhamChiTiet c = spctRepo.findById(e.getKey()).orElseThrow();
            int ton = c.getSoLuongTon() == null ? 0 : c.getSoLuongTon();
            if (ton < e.getValue()) throw ApiException.conflict("Sản phẩm " + c.getMaSpct() + " chỉ còn " + ton + " trong kho (đơn cần " + e.getValue() + ").");
        }
        long tienHangCu = 0;
        for (HoaDonChiTiet ct : cu) tienHangCu += ct.getThanhTien() == null ? 0 : ct.getThanhTien().longValue();
        for (HoaDonChiTiet ct : cu) {
            Integer sl = giuLai.get(ct.getId());
            String ten = ct.getSanPhamChiTiet().getMaSpct();
            if (sl == null) {
                moTa.add("Bỏ " + ten + " x" + ct.getSoLuong());
                chiTietRepo.delete(ct);
            } else if (!sl.equals(ct.getSoLuong())) {
                moTa.add(ten + ": " + ct.getSoLuong() + " → " + sl);
                ct.setSoLuong(sl);
                ct.setThanhTien(ct.getDonGia().multiply(BigDecimal.valueOf(sl)));
                chiTietRepo.save(ct);
            }
        }
        for (int[] t : them.values()) {
            SanPhamChiTiet c = spctRepo.findById(t[0]).orElseThrow();
            long gia = PhieuApDung.giaSauDot(c.getGiaBan() == null ? 0 : c.getGiaBan(), phanTram.getOrDefault(c.getId().longValue(), 0.0));
            HoaDonChiTiet ct = new HoaDonChiTiet();
            ct.setHoaDon(hd);
            ct.setSanPhamChiTiet(c);
            ct.setSoLuong(t[1]);
            ct.setDonGia(BigDecimal.valueOf(gia));
            ct.setThanhTien(BigDecimal.valueOf(gia * t[1]));
            ct.setTrangThai(1);
            chiTietRepo.save(ct);
            boolean coDongCu = cu.stream().anyMatch(x -> x.getSanPhamChiTiet().getId().equals(c.getId()) && giuLai.containsKey(x.getId()));
            moTa.add("Thêm " + c.getMaSpct() + " x" + t[1] + " giá " + tien(gia) + (coDongCu ? " (giá đã đổi nên tách dòng mới)" : ""));
        }
        long tienHang = 0;
        for (HoaDonChiTiet ct : chiTietRepo.findByHoaDon_IdOrderByIdAsc(hd.getId())) tienHang += ct.getThanhTien() == null ? 0 : ct.getThanhTien().longValue();

        // 3. Phiếu giảm giá + phí giao hàng
        long giamCu = hd.getSoTienGiam() == null ? 0 : hd.getSoTienGiam().longValue();
        long phiCu = hd.getPhiVanChuyen() == null ? 0 : hd.getPhiVanChuyen().longValue();
        long thanhTienCu = hd.getThanhTien() == null ? 0 : hd.getThanhTien().longValue();
        PhieuGiamGia phieu = hd.getPhieuGiamGia();
        long giam = 0;
        if (phieu != null) {
            long donMin = phieu.getGiaTriDonHangToiThieu() == null ? 0 : phieu.getGiaTriDonHangToiThieu();
            if (tienHang < donMin) {
                // Trả lại lượt phiếu (và phiếu cá nhân của khách) trước khi gỡ phiếu khỏi đơn - như khi hủy đơn
                String hoan = hoaDonService.hoanLuotPhieu(hd);
                moTa.add("Bỏ phiếu " + phieu.getMaPhieu() + " vì đơn chưa đạt tối thiểu " + tien(donMin) + hoan);
                hd.setPhieuGiamGia(null);
            } else {
                giam = PhieuApDung.soTienGiam(phieu, tienHang);
            }
        }
        long phi = phiSauKhiSua(diaChi, gon(hd.getDiaChiGiaoHang()), tienHang, tienHangCu, phiCu);
        long daTra = daTra(hd);
        if (daTra > 0 && phi != phiCu) {
            throw ApiException.badRequest("Đơn hàng đã thanh toán chỉ cho phép sửa thông tin người nhận và địa chỉ trong phạm vi phí ship bằng nhau.");
        }
        long thanhTien = Math.max(0, tienHang - giam + phi);
        boolean doiNguoiNhan = !hoTen.equals(gon(hd.getHoTenNguoiNhan())) || !sdt.equals(gon(hd.getSdtNguoiNhan())) || !diaChi.equals(gon(hd.getDiaChiGiaoHang()));
        if (doiNguoiNhan) moTa.add(0, "Giao tới: " + hoTen + " · " + sdt + " · " + diaChi);
        if (phi != phiCu) moTa.add("Phí giao hàng " + tien(phiCu) + " → " + tien(phi));
        if (giam != giamCu) moTa.add("Giảm giá " + tien(giamCu) + " → " + tien(giam));
        if (moTa.isEmpty()) throw ApiException.badRequest("Chưa có thay đổi nào so với đơn hiện tại.");

        hd.setHoTenNguoiNhan(hoTen);
        hd.setSdtNguoiNhan(sdt);
        hd.setDiaChiGiaoHang(diaChi);
        hd.setTongTien(BigDecimal.valueOf(tienHang));
        hd.setSoTienGiam(BigDecimal.valueOf(giam));
        hd.setPhiVanChuyen(BigDecimal.valueOf(phi));
        hd.setThanhTien(BigDecimal.valueOf(thanhTien));
        hd.setNgayCapNhat(luc);
        hoaDonRepo.save(hd);

        // 4. Hoàn phí / phụ phí theo số khách đã trả trước
        long chenh = thanhTien - thanhTienCu;
        String tienTe;
        if (daTra > 0 && thanhTien < daTra) {
            long hoan = daTra - thanhTien;
            LichSuThanhToan tt = new LichSuThanhToan();
            tt.setHoaDon(hd);
            tt.setSoTien(BigDecimal.valueOf(-hoan));
            tt.setThoiGian(luc);
            tt.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
            tt.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan());
            tt.setMoTa("Hoàn phí cho khách sau khi chỉnh sửa đơn");
            thanhToanRepo.save(tt);
            tienTe = "Hoàn phí " + tien(hoan) + " cho khách (đã trả trước " + tien(daTra) + ")";
        } else if (daTra > 0 && thanhTien > daTra) {
            tienTe = "Phụ phí " + tien(thanhTien - daTra) + ": khách trả thêm khi nhận hàng";
        } else if (chenh > 0) {
            tienTe = "Khách trả thêm " + tien(chenh) + " khi nhận hàng (COD " + tien(thanhTien) + ")";
        } else if (chenh < 0) {
            tienTe = "Khách trả ít hơn " + tien(-chenh) + " khi nhận hàng (COD " + tien(thanhTien) + ")";
        } else {
            tienTe = "Tổng tiền không đổi";
        }
        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong(HANH_DONG_SUA);
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(luc);
        String noiDung = lyDo + ". " + String.join("; ", moTa) + ". Tổng " + tien(thanhTienCu) + " → " + tien(thanhTien) + ". " + tienTe + ".";
        ls.setMoTa(noiDung.length() > 4000 ? noiDung.substring(0, 4000) : noiDung);
        lichSuRepo.save(ls);

        Map<String, Object> kq = hoaDonService.getChiTietHoaDon(hd.getId());
        Map<String, Object> ketQuaSua = new LinkedHashMap<>();
        ketQuaSua.put("tienHangCu", tienHangCu);
        ketQuaSua.put("thanhTienCu", thanhTienCu);
        ketQuaSua.put("thanhTienMoi", thanhTien);
        ketQuaSua.put("daTra", daTra);
        ketQuaSua.put("hoanPhi", daTra > thanhTien ? daTra - thanhTien : 0);
        ketQuaSua.put("phuPhi", daTra > 0 && thanhTien > daTra ? thanhTien - daTra : 0);
        ketQuaSua.put("moTa", tienTe);
        kq.put("ketQuaSua", ketQuaSua);
        return kq;
    }

    /* ===================== Sửa thông tin giao hàng (tách khỏi Chỉnh sửa đơn) ===================== */

    /** Ghi vào lịch sử khi đổi người nhận / SĐT / địa chỉ giao; mỗi đơn chỉ đổi MỘT lần (nhân viên hoặc khách). */
    public static final String HANH_DONG_SUA_GIAO = "Sửa thông tin giao hàng";

    /** diaChiCuThe + phuongXa + tinhThanh ghép thành địa chỉ giao (giống lúc đặt hàng). lyDo: nhân viên bắt buộc, khách không bắt buộc. */
    public record SuaGiaoHangRequest(String hoTenNguoiNhan, String sdtNguoiNhan, String diaChiCuThe, String phuongXa, String tinhThanh, String lyDo) {
    }

    /** Đơn này còn đổi được thông tin giao hàng không: đơn giao hàng, chưa giao cho đơn vị vận chuyển, chưa đổi lần nào (cả khách lẫn nhân viên). */
    public static boolean duocSuaGiaoHang(HoaDon hd, List<LichSuHoaDon> lichSu) {
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon())) return false;
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt != HoaDon.CHO_XAC_NHAN && tt != HoaDon.DA_XAC_NHAN) return false;
        return lichSu.stream().noneMatch(l -> HANH_DONG_SUA_GIAO.equals(l.getHanhDong()) || HANH_DONG_SUA.equals(l.getHanhDong()));
    }

    /** Nhân viên đổi thông tin giao hàng (nút ở màn chi tiết hóa đơn). */
    @Transactional
    public Map<String, Object> suaThongTinGiaoHang(Integer id, SuaGiaoHangRequest req) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        suaGiaoHang(hd, req, nd.hoTen() == null ? "Nhân viên" : nd.hoTen(), false);
        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    /** Khách tự đổi thông tin giao hàng của đơn mình (nơi gọi đã kiểm tra đơn thuộc khách đang đăng nhập). */
    @Transactional
    public void khachSuaThongTinGiaoHang(Integer idHoaDon, SuaGiaoHangRequest req) {
        HoaDon hd = hoaDonRepo.findById(idHoaDon).orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn hàng."));
        suaGiaoHang(hd, req, "Khách hàng", true);
    }

    private void suaGiaoHang(HoaDon hd, SuaGiaoHangRequest req, String nguoi, boolean laKhach) {
        List<LichSuHoaDon> lichSu = lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId());
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon())) throw ApiException.conflict("Đơn tại quầy không có thông tin giao hàng.");
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt != HoaDon.CHO_XAC_NHAN && tt != HoaDon.DA_XAC_NHAN) {
            throw ApiException.conflict("Đơn đã giao cho đơn vị vận chuyển hoặc đã kết thúc, không đổi được thông tin giao hàng.");
        }
        if (!duocSuaGiaoHang(hd, lichSu)) {
            throw new ApiException(HttpStatus.CONFLICT, "Đơn " + hd.getMaHoaDon() + " đã đổi thông tin giao hàng 1 lần, không đổi thêm được.", "DA_SUA_GIAO_HANG", null);
        }
        if (req == null) throw ApiException.badRequest("Thiếu thông tin giao hàng.");
        LoiForm loi = new LoiForm();
        String hoTen = gon(req.hoTenNguoiNhan());
        String sdt = req.sdtNguoiNhan() == null ? "" : req.sdtNguoiNhan().trim().replaceAll("[\\s.-]", "");
        String cuThe = gon(req.diaChiCuThe());
        String phuong = gon(req.phuongXa());
        String tinh = gon(req.tinhThanh());
        String lyDo = gon(req.lyDo());
        if (hoTen.isEmpty()) loi.them("hoTenNguoiNhan", "Vui lòng nhập tên người nhận.");
        else if (hoTen.length() > 255) loi.them("hoTenNguoiNhan", "Tên người nhận tối đa 255 ký tự.");
        if (!sdt.matches("0[35789]\\d{8}")) loi.them("sdtNguoiNhan", "Số điện thoại gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09.");
        if (tinh.isEmpty()) loi.them("tinhThanh", "Vui lòng chọn Tỉnh/Thành phố.");
        if (phuong.isEmpty()) loi.them("phuongXa", "Vui lòng chọn Phường/Xã.");
        if (cuThe.length() < 3) loi.them("diaChiCuThe", "Vui lòng nhập số nhà, tên đường.");
        if (!laKhach && lyDo.isEmpty()) loi.them("lyDo", "Vui lòng ghi lý do (vd: khách gọi đổi địa chỉ).");
        if (lyDo.length() > 500) loi.them("lyDo", "Lý do tối đa 500 ký tự.");
        String diaChi = cuThe + ", " + phuong + ", " + tinh;
        if (diaChi.length() > 500) loi.them("diaChiCuThe", "Địa chỉ tối đa 500 ký tự.");
        loi.nemNeuCoLoi();

        String diaChiCu = gon(hd.getDiaChiGiaoHang());
        boolean doi = !hoTen.equals(gon(hd.getHoTenNguoiNhan())) || !sdt.equals(gon(hd.getSdtNguoiNhan())) || !diaChi.equals(diaChiCu);
        if (!doi) throw ApiException.badRequest("Thông tin giao hàng chưa thay đổi.");

        LocalDateTime luc = bayGio();
        long tienHang = hd.getTongTien() == null ? 0 : hd.getTongTien().longValue();
        long giam = hd.getSoTienGiam() == null ? 0 : hd.getSoTienGiam().longValue();
        long phiCu = hd.getPhiVanChuyen() == null ? 0 : hd.getPhiVanChuyen().longValue();
        long thanhTienCu = hd.getThanhTien() == null ? 0 : hd.getThanhTien().longValue();
        long phi = phiSauKhiSua(diaChi, diaChiCu, tienHang, tienHang, phiCu);
        long daTra = daTra(hd);
        // Với đơn đã thanh toán: chỉ cho phép sửa thông tin người nhận và địa chỉ trong phạm vi phí ship bằng nhau
        if (daTra > 0 && phi != phiCu) {
            throw ApiException.badRequest("Đơn hàng đã thanh toán chỉ cho phép sửa thông tin người nhận và địa chỉ trong phạm vi phí ship bằng nhau.");
        }
        long thanhTien = Math.max(0, tienHang - giam + phi);

        String truoc = gon(hd.getHoTenNguoiNhan()) + " · " + gon(hd.getSdtNguoiNhan()) + " · " + diaChiCu;
        hd.setHoTenNguoiNhan(hoTen);
        hd.setSdtNguoiNhan(sdt);
        hd.setDiaChiGiaoHang(diaChi);
        hd.setPhiVanChuyen(BigDecimal.valueOf(phi));
        hd.setThanhTien(BigDecimal.valueOf(thanhTien));
        hd.setNgayCapNhat(luc);
        if (!laKhach) ganNhanVienXuLy(hd, XacThuc.hienTai().filter(NguoiDung::laNhanVien).orElse(null));
        hoaDonRepo.save(hd);
        String tienTe = ghiTienSauKhiSua(hd, thanhTienCu, thanhTien, luc);

        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong(HANH_DONG_SUA_GIAO);
        ls.setNguoiThaoTac(nguoi);
        ls.setThoiGian(luc);
        String noiDung = (lyDo.isEmpty() ? "" : lyDo + ". ") + "Giao tới: " + hoTen + " · " + sdt + " · " + diaChi + " (trước: " + truoc + ")"
                + (phi != phiCu ? ". Phí giao hàng " + tien(phiCu) + " → " + tien(phi) : "") + ". " + tienTe + ".";
        ls.setMoTa(noiDung.length() > 4000 ? noiDung.substring(0, 4000) : noiDung);
        lichSuRepo.save(ls);
    }

    /** Sau khi đổi tổng tiền: khách đã trả trước nhiều hơn thì ghi hoàn phí (âm), ít hơn thì phụ phí thu khi giao; trả câu mô tả. */
    private String ghiTienSauKhiSua(HoaDon hd, long thanhTienCu, long thanhTien, LocalDateTime luc) {
        long daTra = daTra(hd);
        long chenh = thanhTien - thanhTienCu;
        if (daTra > 0 && thanhTien < daTra) {
            long hoan = daTra - thanhTien;
            LichSuThanhToan tt = new LichSuThanhToan();
            tt.setHoaDon(hd);
            tt.setSoTien(BigDecimal.valueOf(-hoan));
            tt.setThoiGian(luc);
            tt.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
            tt.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan());
            tt.setMoTa("Hoàn phí cho khách sau khi đổi thông tin giao hàng");
            thanhToanRepo.save(tt);
            return "Hoàn phí " + tien(hoan) + " cho khách (đã trả trước " + tien(daTra) + ")";
        }
        if (daTra > 0 && thanhTien > daTra) return "Phụ phí " + tien(thanhTien - daTra) + ": khách trả thêm khi nhận hàng";
        if (chenh > 0) return "Khách trả thêm " + tien(chenh) + " khi nhận hàng (COD " + tien(thanhTien) + ")";
        if (chenh < 0) return "Khách trả ít hơn " + tien(-chenh) + " khi nhận hàng (COD " + tien(thanhTien) + ")";
        return "Tổng tiền không đổi";
    }

    /** Kiểm tra các sản phẩm trong đơn có đủ hàng trong kho không (rỗng nếu đủ hàng). */
    public List<String> danhSachThieuHang(HoaDon hd) {
        return hoaDonService.danhSachThieuHang(hd);
    }

    /** Trừ tồn kho có điều kiện cho các sản phẩm trong đơn. */
    public void truTonKho(HoaDon hd) {
        Map<Integer, Integer> canTru = new LinkedHashMap<>();
        Map<Integer, SanPhamChiTiet> bienThe = new LinkedHashMap<>();
        for (HoaDonChiTiet ct : chiTietRepo.findByHoaDon_IdOrderByIdAsc(hd.getId())) {
            SanPhamChiTiet spct = ct.getSanPhamChiTiet();
            int sl = ct.getSoLuong() == null ? 0 : ct.getSoLuong();
            if (spct == null || spct.getId() == null || sl <= 0) continue;
            bienThe.putIfAbsent(spct.getId(), spct);
            canTru.merge(spct.getId(), sl, Integer::sum);
        }
        for (Map.Entry<Integer, Integer> e : canTru.entrySet()) {
            if (spctRepo.truTonKho(e.getKey(), e.getValue()) == 0) {
                SanPhamChiTiet fresh = spctRepo.findById(e.getKey()).orElse(bienThe.get(e.getKey()));
                int ton = fresh == null || fresh.getSoLuongTon() == null ? 0 : fresh.getSoLuongTon();
                throw ApiException.conflict("Sản phẩm " + (fresh != null ? fresh.getMaSpct() : "") + " không đủ tồn kho (kho còn " + ton + ", đơn cần " + e.getValue() + ").");
            }
        }
    }

    /** Đơn online chuyển khoản: nhân viên đối chiếu sao kê rồi xác nhận đã nhận đủ tiền (ghi khoản đã thanh toán). */
    @Transactional
    public Map<String, Object> xacNhanThanhToan(Integer id, XacNhanThanhToanRequest req) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon()) || !laChuyenKhoanOnline(hd.getIdPhuongThucThanhToan())) {
            throw ApiException.conflict("Chỉ xác nhận chuyển khoản cho đơn online khách chọn chuyển khoản hoặc quét mã.");
        }
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt == HoaDon.DA_HUY || tt == HoaDon.HOAN_THANH || tt == HoaDon.HOAN_TIEN) throw ApiException.conflict("Đơn đã kết thúc.");
        long con = (hd.getThanhTien() == null ? 0 : hd.getThanhTien().longValue()) - daTra(hd);
        if (con <= 0) throw ApiException.conflict("Đơn đã được thanh toán đủ.");

        boolean chuaTruKho = tt == HoaDon.CHO_XAC_NHAN;
        if (chuaTruKho) {
            List<String> thieu = danhSachThieuHang(hd);
            if (!thieu.isEmpty()) {
                throw ApiException.conflict("Không thể thanh toán do sản phẩm trong đơn đã hết hàng: "
                        + String.join("; ", thieu) + ". Hãy hủy đơn hoặc liên hệ khách.");
            }
        }

        String ma = req == null || req.maGiaoDich() == null ? null : req.maGiaoDich().trim();
        if (ma != null && ma.length() > 100) throw ApiException.badRequest("Mã giao dịch tối đa 100 ký tự.");
        LocalDateTime luc = bayGio();
        LichSuThanhToan t = new LichSuThanhToan();
        t.setHoaDon(hd);
        t.setSoTien(BigDecimal.valueOf(con));
        t.setMaGiaoDich(ma == null || ma.isEmpty() ? null : ma);
        t.setThoiGian(luc);
        t.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
        t.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan());
        t.setMoTa("Khách chuyển khoản trước (nhân viên đã đối chiếu sao kê)");
        thanhToanRepo.save(t);
        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong("Xác nhận thanh toán");
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(luc);
        ls.setMoTa("Đã nhận chuyển khoản " + tien(con) + (t.getMaGiaoDich() == null ? "" : " (mã GD " + t.getMaGiaoDich() + ")"));
        lichSuRepo.save(ls);

        // Cô review 14/11 [30:53] ("tại sao lại là đã xác nhận?"): nhận tiền chỉ ghi "đã thanh toán", đơn vẫn Chờ xác nhận,
        // nhân viên bấm "Xác nhận đơn" (lúc đó mới trừ kho).
        ganNhanVienXuLy(hd, nd);
        hd.setNgayCapNhat(luc);
        hoaDonRepo.save(hd);
        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    /**
     * Admin đổi đơn online chuyển khoản chưa thanh toán sang COD khi khách liên hệ (không phải chờ hết 5 phút).
     */
    @Transactional
    public Map<String, Object> adminDoiSangCod(Integer id) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon()) || !laChuyenKhoanOnline(hd.getIdPhuongThucThanhToan())) {
            throw ApiException.conflict("Chỉ đổi sang COD cho đơn online chọn thanh toán chuyển khoản hoặc quét mã.");
        }
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt != HoaDon.CHO_XAC_NHAN) {
            throw ApiException.conflict("Chỉ đổi sang COD khi đơn đang ở trạng thái Chờ xác nhận.");
        }
        long daTra = daTra(hd);
        if (daTra > 0) {
            throw ApiException.conflict("Đơn đã được thanh toán, không thể chuyển sang COD.");
        }
        LocalDateTime luc = bayGio();
        hd.setIdPhuongThucThanhToan(1); // 1 = COD (Thanh toán khi nhận hàng)
        hd.setNgayCapNhat(luc);
        ganNhanVienXuLy(hd, nd);
        hoaDonRepo.save(hd);

        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong("Đổi phương thức thanh toán");
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(luc);
        ls.setMoTa("Nhân viên đổi phương thức thanh toán sang COD (thanh toán khi nhận hàng) theo yêu cầu khi khách liên hệ.");
        lichSuRepo.save(ls);

        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    /**
     * Nhân viên xác nhận đã nhận tiền COD trước khi hoàn thành đơn.
     */
    @Transactional
    public Map<String, Object> xacNhanTienCod(Integer id) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon())) {
            throw ApiException.conflict("Chỉ xác nhận tiền COD cho đơn giao hàng.");
        }
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt == HoaDon.DA_HUY || tt == HoaDon.HOAN_THANH || tt == HoaDon.HOAN_TIEN) {
            throw ApiException.conflict("Đơn đã kết thúc, không thể xác nhận tiền COD.");
        }
        long thanhTien = hd.getThanhTien() == null ? 0 : hd.getThanhTien().longValue();
        long daTra = daTra(hd);
        long conLai = thanhTien - daTra;
        if (conLai <= 0) {
            throw ApiException.conflict("Đơn hàng đã được thanh toán đủ tiền.");
        }
        LocalDateTime luc = bayGio();
        LichSuThanhToan t = new LichSuThanhToan();
        t.setHoaDon(hd);
        t.setSoTien(BigDecimal.valueOf(conLai));
        t.setThoiGian(luc);
        t.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
        t.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan() != null ? hd.getIdPhuongThucThanhToan() : 1);
        t.setMoTa("Xác nhận đã nhận đủ tiền COD từ khách hàng / đơn vị vận chuyển");
        thanhToanRepo.save(t);

        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong("Xác nhận tiền COD");
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(luc);
        ls.setMoTa("Nhân viên xác nhận đã nhận đủ tiền COD " + tien(conLai));
        lichSuRepo.save(ls);

        ganNhanVienXuLy(hd, nd);
        hd.setNgayCapNhat(luc);
        hoaDonRepo.save(hd);

        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    /**
     * Nhân viên báo khách biết sản phẩm trong đơn online tạm hết hàng (quầy / đơn khác vừa mua hết): gửi thư chăm sóc khách,
     * ghi lịch sử; đơn giữ nguyên "Chờ xác nhận", không hủy. Đơn vẫn đủ hàng thì báo lỗi, không gửi.
     */
    @Transactional
    public Map<String, Object> baoHetHang(Integer id) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon()) || !Integer.valueOf(HoaDon.CHO_XAC_NHAN).equals(hd.getTrangThai())) {
            throw ApiException.conflict("Chỉ báo hết hàng cho đơn giao hàng đang \"Chờ xác nhận\".");
        }
        List<String> thieu = danhSachThieuHang(hd);
        if (thieu.isEmpty()) throw ApiException.conflict("Đơn " + hd.getMaHoaDon() + " vẫn đủ hàng trong kho, không cần báo khách.");
        String email = emailNhanThongBao(hd);
        long daTra = daTra(hd);
        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong(HANH_DONG_BAO_HET_HANG);
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(bayGio());
        String moTa = "Sản phẩm tạm hết hàng: " + String.join("; ", thieu) + ". "
                + (email != null ? "Đã gửi thư báo tới " + email + "." : "Khách không có email, cần gọi điện báo khách.")
                + " Đơn được giữ ở Chờ xác nhận.";
        ls.setMoTa(moTa.length() > 4000 ? moTa.substring(0, 4000) : moTa);
        lichSuRepo.save(ls);
        guiThuHetHang(hd, thieu, daTra > 0 ? tien(daTra) : null);
        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    private void guiThuHetHang(HoaDon hd, List<String> thieu, String daChuyenKhoan) {
        if (mailService == null) return;
        String email = emailNhanThongBao(hd);
        if (email != null) mailService.guiThongBaoHetHang(tenNhanThongBao(hd), email, hd.getMaHoaDon(), thieu, daChuyenKhoan);
    }

    /** Đơn đã hủy mà khách đã chuyển khoản tiền: nhân viên xác nhận đã chuyển khoản hoàn trả tiền cho khách. */
    @Transactional
    public Map<String, Object> xacNhanHoanTien(Integer id, XacNhanThanhToanRequest req) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt != HoaDon.DA_HUY) {
            throw ApiException.conflict("Chỉ xác nhận hoàn tiền cho đơn đã hủy có tiền thanh toán của khách.");
        }
        long tongDaTra = daTra(hd);
        if (tongDaTra <= 0) {
            throw ApiException.conflict("Đơn này không có tiền cần hoàn.");
        }
        String ma = req == null || req.maGiaoDich() == null ? null : req.maGiaoDich().trim();
        if (ma != null && ma.length() > 100) throw ApiException.badRequest("Mã giao dịch tối đa 100 ký tự.");
        LocalDateTime luc = bayGio();

        // Ghi nhận hoặc cập nhật khoản hoàn tiền âm
        LichSuThanhToan hoan = null;
        for (LichSuThanhToan x : thanhToanRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId())) {
            if (x.getTrangThai() != null && x.getTrangThai() == 0 && x.getSoTien() != null && x.getSoTien().signum() < 0) {
                hoan = x;
                break;
            }
        }
        if (hoan == null) {
            hoan = new LichSuThanhToan();
            hoan.setHoaDon(hd);
            hoan.setSoTien(BigDecimal.valueOf(tongDaTra).negate());
        }
        hoan.setMaGiaoDich(ma == null || ma.isEmpty() ? null : ma);
        hoan.setThoiGian(luc);
        hoan.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
        hoan.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan());
        hoan.setMoTa("Nhân viên xác nhận đã hoàn tiền cho khách" + (ma == null || ma.isEmpty() ? "" : " (mã GD hoàn: " + ma + ")"));
        thanhToanRepo.save(hoan);

        // Chuyển sang HOAN_TIEN (mã 7)
        hd.setTrangThai(HoaDon.HOAN_TIEN);
        hd.setNgayCapNhat(luc);
        ganNhanVienXuLy(hd, nd);
        hoaDonRepo.save(hd);

        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong("Hoàn tiền");
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(luc);
        String email = emailNhanThongBao(hd);
        ls.setMoTa("Đã hoàn trả " + tien(tongDaTra) + " cho khách" + (ma == null || ma.isEmpty() ? "" : " (mã GD " + ma + ")")
                + (email != null ? ". Đã gửi thư báo tới " + email : ""));
        lichSuRepo.save(ls);
        if (mailService != null && email != null) mailService.guiDaHoanTien(tenNhanThongBao(hd), email, hd.getMaHoaDon(), tien(tongDaTra), ma);

        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    /**
     * Trả hàng / hoàn tiền sau khi đơn Đã giao hoặc Đã hoàn thành:
     * ghi khoản hoàn âm vào lich_su_thanh_toan, tùy chọn cộng lại tồn kho (bỏ chọn nếu hàng lỗi/hỏng),
     * chuyển hóa đơn sang trạng thái HOAN_TIEN (mã 7), ghi lịch sử thao tác và gửi email báo khách nếu có.
     */
    @Transactional
    public Map<String, Object> hoanTienSauGiao(Integer id, HoanTienSauGiaoRequest req) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt != HoaDon.DA_GIAO && tt != HoaDon.HOAN_THANH) {
            throw ApiException.conflict("Chỉ hoàn tiền sau giao cho đơn đang ở trạng thái Đã giao hàng hoặc Đã hoàn thành.");
        }
        long tongDaTra = daTra(hd);
        long phiShip = Integer.valueOf(HoaDon.TAI_QUAY).equals(hd.getLoaiDon()) || hd.getPhiVanChuyen() == null
                ? 0L
                : Math.max(0L, hd.getPhiVanChuyen().longValue());
        long toiDaHoan = Math.max(0L, tongDaTra - phiShip);
        if (toiDaHoan <= 0) {
            throw ApiException.conflict("Đơn này không có tiền hàng để hoàn (phí vận chuyển không được hoàn lại sau khi đã giao).");
        }
        if (req == null) {
            throw ApiException.badRequest("Thiếu thông tin hoàn tiền.");
        }

        LoiForm loi = new LoiForm();
        long soTienHoan = req.soTienHoan() == null ? 0L : req.soTienHoan().longValue();
        if (soTienHoan <= 0) {
            loi.them("soTienHoan", "Số tiền hoàn phải lớn hơn 0.");
        } else if (soTienHoan > toiDaHoan) {
            loi.them("soTienHoan", "Số tiền hoàn tối đa là " + tien(toiDaHoan)
                    + (phiShip > 0 ? " (không hoàn phí vận chuyển " + tien(phiShip) + ")." : "."));
        }
        String lyDo = gon(req.lyDo());
        if (lyDo.isEmpty()) {
            loi.them("lyDo", "Vui lòng nhập lý do hoàn tiền.");
        } else if (lyDo.length() > 500) {
            loi.them("lyDo", "Lý do hoàn tiền tối đa 500 ký tự.");
        }
        String ma = req.maGiaoDich() == null ? null : req.maGiaoDich().trim();
        if (ma != null && ma.length() > 100) {
            loi.them("maGiaoDich", "Mã giao dịch tối đa 100 ký tự.");
        }
        loi.nemNeuCoLoi();

        boolean congTonKho = Boolean.TRUE.equals(req.hoanTonKho());
        if (congTonKho) {
            hoaDonService.hoanTonKho(hd);
        }

        Integer idPtHoan = req.idPhuongThucHoan() != null ? req.idPhuongThucHoan() : hd.getIdPhuongThucThanhToan();
        String tenPt = Integer.valueOf(1).equals(idPtHoan) ? "Tiền mặt" : "Chuyển khoản";
        LocalDateTime luc = bayGio();

        LichSuThanhToan hoan = new LichSuThanhToan();
        hoan.setHoaDon(hd);
        hoan.setSoTien(BigDecimal.valueOf(soTienHoan).negate());
        hoan.setMaGiaoDich(ma == null || ma.isEmpty() ? null : ma);
        hoan.setThoiGian(luc);
        hoan.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
        hoan.setIdPhuongThucThanhToan(idPtHoan);
        String moTaTt = "Hoàn tiền sau giao hàng (" + tenPt + "): " + lyDo
                + (ma == null || ma.isEmpty() ? "" : " (mã GD hoàn: " + ma + ")");
        hoan.setMoTa(moTaTt.length() > 500 ? moTaTt.substring(0, 500) : moTaTt);
        thanhToanRepo.save(hoan);

        hd.setTrangThai(HoaDon.HOAN_TIEN);
        hd.setNgayCapNhat(luc);
        ganNhanVienXuLy(hd, nd);
        hoaDonRepo.save(hd);

        String email = emailNhanThongBao(hd);
        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong("Hoàn tiền");
        ls.setNguoiThaoTac(nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        ls.setThoiGian(luc);
        String moTaLs = "Hoàn trả " + tien(soTienHoan) + " (" + tenPt + ")"
                + (ma == null || ma.isEmpty() ? "" : " · mã GD " + ma)
                + " · Lý do: " + lyDo
                + (congTonKho ? " · Đã cộng lại tồn kho" : " · Không cộng tồn kho (hàng lỗi/hỏng)")
                + (email != null ? " · Đã gửi thư báo tới " + email : "");
        ls.setMoTa(moTaLs.length() > 4000 ? moTaLs.substring(0, 4000) : moTaLs);
        lichSuRepo.save(ls);

        if (mailService != null && email != null) {
            mailService.guiDaHoanTien(tenNhanThongBao(hd), email, hd.getMaHoaDon(), tien(soTienHoan), ma);
        }

        return hoaDonService.getChiTietHoaDon(hd.getId());
    }

    /**
     * Ngân hàng / cổng thanh toán báo "tiền đã vào tài khoản" (webhook): tự ghi khoản đã thanh toán cho đơn online chuyển khoản.
     * Không cần nhân viên đối chiếu sao kê. Idempotent theo `maGiaoDich` (webhook gửi lại thì không ghi trùng).
     *
     * @return mô tả kết quả để trả lại cho bên gọi (log), không bao giờ ném lỗi vì đơn không hợp lệ
     */
    @Transactional
    public String ghiNhanChuyenKhoanTuDong(String maHoaDon, long soTien, String maGiaoDich, String noiDung) {
        if (maHoaDon == null || soTien <= 0) return "Bỏ qua: thiếu mã đơn hoặc số tiền.";
        HoaDon hd = hoaDonRepo.findFirstByMaHoaDonIgnoreCase(maHoaDon.trim()).orElse(null);
        if (hd == null) return "Bỏ qua: không có đơn " + maHoaDon;
        if (!Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon()) || !laChuyenKhoanOnline(hd.getIdPhuongThucThanhToan())) {
            return "Bỏ qua: đơn " + hd.getMaHoaDon() + " không phải đơn chuyển khoản hoặc quét mã online.";
        }
        int tt = hd.getTrangThai() == null ? HoaDon.CHO_XAC_NHAN : hd.getTrangThai();
        if (tt == HoaDon.DA_HUY || tt == HoaDon.HOAN_THANH || tt == HoaDon.HOAN_TIEN) {
            return "Bỏ qua: đơn " + hd.getMaHoaDon() + " đã kết thúc (cần hoàn tiền thủ công nếu khách đã chuyển).";
        }

        LocalDateTime luc = bayGio();
        boolean chuaTruKho = tt == HoaDon.CHO_XAC_NHAN;
        if (chuaTruKho) {
            List<String> thieu = danhSachThieuHang(hd);
            if (!thieu.isEmpty()) {
                String ma = maGiaoDich == null ? null : maGiaoDich.trim();
                if (ma != null && ma.length() > 100) ma = ma.substring(0, 100);

                if (ma != null && !ma.isEmpty()) {
                    for (LichSuThanhToan x : thanhToanRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId())) {
                        if (ma.equals(x.getMaGiaoDich())) return "Bỏ qua: giao dịch " + ma + " đã ghi nhận trước đó.";
                    }
                }
                // Góp ý 14/11 (video 22:22 [12:42–14:03]): KHÔNG tự hủy. Ghi nhận tiền, đơn giữ "Chờ xác nhận" (đơn treo, chưa trừ kho),
                // gửi thư chăm sóc khách; nhân viên gọi khách để đổi sản phẩm khác / chờ hàng về / hủy và hoàn tiền.
                LichSuThanhToan t = new LichSuThanhToan();
                t.setHoaDon(hd);
                t.setSoTien(BigDecimal.valueOf(soTien));
                t.setMaGiaoDich(ma == null || ma.isEmpty() ? null : ma);
                t.setThoiGian(luc);
                t.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
                t.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan());
                t.setMoTa("Khách chuyển khoản VietQR nhưng sản phẩm tạm hết hàng (đơn được giữ, chờ liên hệ khách)");
                thanhToanRepo.save(t);

                String moTa = "Khách đã chuyển khoản " + tien(soTien) + " nhưng sản phẩm tạm hết hàng: " + String.join("; ", thieu)
                        + ". Đơn được giữ ở Chờ xác nhận, đã gửi thư báo khách; nhân viên liên hệ khách để đổi sản phẩm khác, chờ hàng về hoặc hủy và hoàn tiền.";
                LichSuHoaDon lsThieu = new LichSuHoaDon();
                lsThieu.setHoaDon(hd);
                lsThieu.setHanhDong(HANH_DONG_BAO_HET_HANG);
                lsThieu.setNguoiThaoTac("Hệ thống");
                lsThieu.setThoiGian(luc);
                lsThieu.setMoTa(moTa.length() > 4000 ? moTa.substring(0, 4000) : moTa);
                lichSuRepo.save(lsThieu);

                guiThuHetHang(hd, thieu, tien(soTien));

                return "Đã ghi nhận " + tien(soTien) + " nhưng sản phẩm tạm hết hàng: " + String.join("; ", thieu)
                        + ". Đơn được giữ (không hủy), đã gửi thư báo khách.";
            }
        }

        String ma = maGiaoDich == null ? null : maGiaoDich.trim();
        if (ma != null && ma.length() > 100) ma = ma.substring(0, 100);
        if (ma != null && !ma.isEmpty()) {
            for (LichSuThanhToan x : thanhToanRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId())) {
                if (ma.equals(x.getMaGiaoDich())) return "Bỏ qua: giao dịch " + ma + " đã ghi nhận trước đó.";
            }
        }
        LichSuThanhToan t = new LichSuThanhToan();
        t.setHoaDon(hd);
        t.setSoTien(BigDecimal.valueOf(soTien));
        t.setMaGiaoDich(ma == null || ma.isEmpty() ? null : ma);
        t.setThoiGian(luc);
        t.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
        t.setIdPhuongThucThanhToan(hd.getIdPhuongThucThanhToan());
        t.setMoTa("Khách chuyển khoản VietQR (hệ thống tự đối chiếu)");
        thanhToanRepo.save(t);
        long conLai = (hd.getThanhTien() == null ? 0 : hd.getThanhTien().longValue()) - daTra(hd);
        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong("Xác nhận thanh toán");
        ls.setNguoiThaoTac("Hệ thống");
        ls.setThoiGian(luc);
        String ghiChu = "Tự động ghi nhận chuyển khoản " + tien(soTien) + (t.getMaGiaoDich() == null ? "" : " (mã GD " + t.getMaGiaoDich() + ")")
                + (conLai > 0 ? " - còn thiếu " + tien(conLai) : conLai < 0 ? " - khách chuyển dư " + tien(-conLai) : "");
        ls.setMoTa(ghiChu.length() > 480 ? ghiChu.substring(0, 480) : ghiChu);
        lichSuRepo.save(ls);

        // Cô review 14/11 [30:53]: không tự chuyển sang "Đã xác nhận" (người làm "HỆ THỐNG"). Tiền về chỉ ghi nhận đã thanh toán;
        // đơn vẫn Chờ xác nhận, chưa trừ kho, nhân viên kiểm tra rồi bấm "Xác nhận đơn".
        hd.setNgayCapNhat(luc);
        hoaDonRepo.save(hd);

        return "Đã ghi nhận " + tien(soTien) + " cho đơn " + hd.getMaHoaDon() + (conLai > 0 ? " (còn thiếu " + tien(conLai) + ")" : "");
    }

    /**
     * Phí giao hàng sau khi sửa đơn.
     * <ul>
     *   <li>Địa chỉ và tiền hàng đều giữ nguyên: giữ phí của đơn (phí có thể do nhân viên nhập lúc bán tại quầy).</li>
     *   <li>Tiền hàng mới đạt ngưỡng miễn phí vận chuyển: 0.</li>
     *   <li>Đổi địa chỉ: tính lại theo tỉnh ở cuối địa chỉ mới (không nhận ra tỉnh thì giữ phí cũ).</li>
     *   <li>Chỉ đổi sản phẩm làm đơn tụt dưới ngưỡng, mà trước đó đơn được miễn phí nhờ đạt ngưỡng: tính lại theo tỉnh
     *       (không nhận ra tỉnh thì lấy phí mặc định). Còn lại giữ phí cũ.</li>
     * </ul>
     */
    long phiSauKhiSua(String diaChiMoi, String diaChiCu, long tienHang, long tienHangCu, long phiCu) {
        boolean doiDiaChi = diaChiMoi != null && !diaChiMoi.equals(diaChiCu);
        if (!doiDiaChi && tienHang == tienHangCu) return phiCu;
        if (caiDatVanChuyen.mienPhi(tienHang)) return 0L;
        Long phiTheoTinh = phiVanChuyen != null
                ? java.util.Optional.ofNullable(phiVanChuyen.tinhTheoDiaChi(diaChiMoi)).map(PhiVanChuyenService.KetQua::phi).orElse(null)
                : PhiVanChuyenTinh.phiTheoDiaChi(diaChiMoi);
        if (doiDiaChi) return phiTheoTinh != null ? phiTheoTinh : phiCu;
        boolean truocDuocMienPhi = phiCu == 0 && caiDatVanChuyen.mienPhi(tienHangCu);
        return truocDuocMienPhi ? (phiTheoTinh != null ? phiTheoTinh : PhiVanChuyenTinh.PHI_MAC_DINH) : phiCu;
    }

    private long daTra(HoaDon hd) {
        long s = 0;
        for (LichSuThanhToan tt : thanhToanRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId())) {
            if (tt.getTrangThai() != null && tt.getTrangThai() == LichSuThanhToan.DA_THANH_TOAN && tt.getSoTien() != null) s += tt.getSoTien().longValue();
        }
        return s;
    }

    private static String gon(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    private static String tien(long v) {
        return GiaoCaService.dinhDangTien(BigDecimal.valueOf(v));
    }

    private String emailNhanThongBao(HoaDon hd) {
        for (LichSuHoaDon ls : lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId())) {
            String e = MailService.emailTrongMoTa(ls.getMoTa());
            if (e != null) return e;
        }
        String e = hd.getKhachHang() == null ? null : hd.getKhachHang().getEmail();
        return e != null && e.contains("@") ? e.trim() : null;
    }

    private String tenNhanThongBao(HoaDon hd) {
        if (hd.getHoTenNguoiNhan() != null && !hd.getHoTenNguoiNhan().isBlank()) return hd.getHoTenNguoiNhan().trim();
        if (hd.getKhachHang() != null && hd.getKhachHang().getHoTen() != null && !hd.getKhachHang().getHoTen().isBlank()) {
            return hd.getKhachHang().getHoTen().trim();
        }
        return "quý khách";
    }
}
