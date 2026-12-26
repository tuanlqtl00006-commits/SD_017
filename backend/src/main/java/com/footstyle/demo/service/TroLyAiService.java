package com.footstyle.demo.service;

import com.footstyle.demo.entity.TinNhan;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.service.TroLyClaude.Luot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Trợ lý trả lời bằng Claude, dựa trên dữ liệu thật của cửa hàng gửi kèm câu hỏi. Không giữ giao dịch CSDL trong lúc chờ Claude.
 * <ul>
 *   <li>Chỉ gửi sản phẩm đang bán, khuyến mãi công khai, chính sách. Đơn hàng, doanh thu, thông tin khách không gửi; số điện thoại, email,
 *       dãy số dài khách gõ vào được che trước khi gửi.</li>
 *   <li>Tra đơn, chuyển nhân viên, các nút gợi ý bấm sẵn vẫn trả lời theo luật ({@link TroLyAoService}).</li>
 *   <li>Câu trả lời có số tiền không nằm trong dữ liệu hay cuộc chat thì bỏ, dùng luật; thẻ sản phẩm chỉ nhận id đang bán.</li>
 *   <li>Trợ lý nhân viên: Claude chỉ đoán nhân viên muốn xem gì, số liệu do {@link TroLyNoiBoService} lấy theo đúng quyền.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class TroLyAiService {

    private static final Logger log = LoggerFactory.getLogger(TroLyAiService.class);
    static final int SO_LUOT_NGU_CANH = 10;
    static final int SO_THE_TOI_DA = 5;

    public enum HanhDong { KHONG, GAP_NHAN_VIEN, CHON_DON }

    /** Dạng câu trả lời Claude phải theo. */
    public record DapKhach(String noiDung, List<Integer> idSanPham, HanhDong hanhDong) {
    }

    /** Việc nhân viên muốn trợ lý làm; {@code cauHoi} là câu mà {@link TroLyNoiBoService} hiểu. */
    public enum LenhNoiBo {
        DOANH_THU_HOM_NAY("doanh thu hôm nay"), DOANH_THU_HOM_QUA("doanh thu hôm qua"), DOANH_THU_TUAN_NAY("doanh thu tuần này"),
        DOANH_THU_THANG_NAY("doanh thu tháng này"), DON_CHO_XAC_NHAN("đơn chờ xác nhận"), SAP_HET_HANG("sản phẩm sắp hết hàng"),
        TON_KHO("tồn kho"), CA_CUA_TOI("ca của tôi"), LICH_CUA_TOI("lịch của tôi"), LICH_HOM_NAY("ai làm ca hôm nay"),
        CACH_BAN_TAI_QUAY("cách bán tại quầy"), CACH_GIAO_CA("cách giao ca"), CACH_DOI_TRANG_THAI_DON("cách đổi trạng thái"),
        CACH_THEM_KHACH("cách thêm khách"), CACH_XEP_LICH("cách xếp lịch"), CACH_THEM_NHAN_VIEN("cách thêm nhân viên"),
        CACH_TAO_PHIEU("cách tạo phiếu"), CACH_DOI_MAT_KHAU("cách đổi mật khẩu"), CACH_CHAT_KHACH("cách trả lời khách"),
        TU_VAN_SAN_PHAM(null), KHONG_RO(null);

        final String cauHoi;

        LenhNoiBo(String cauHoi) {
            this.cauHoi = cauHoi;
        }
    }

    public record YNoiBo(LenhNoiBo lenh, String tenSanPham) {
    }

    private final TroLyClaude claude;
    private final TroLyAoService troLy;
    private final TroLyNoiBoService noiBo;

    /* ===================== Khách ===================== */

    static final String HUONG_DAN_KHACH = """
            Bạn là trợ lý ảo của cửa hàng vợt cầu lông %s, đang nhắn tin với khách trên trang bán hàng. Phần DỮ LIỆU bên dưới là toàn bộ \
            những gì bạn biết về cửa hàng.

            Trả lời bằng tiếng Việt, xưng "mình", gọi khách là "bạn", giọng thân thiện. Khung chat nhỏ nên viết ngắn, thường 2 đến 5 câu; \
            liệt kê thì mỗi ý một dòng, mở đầu bằng "• ". Khung chat không hiện được Markdown.

            Mọi thông tin về sản phẩm, giá, khuyến mãi, giao hàng, thanh toán, chính sách phải lấy từ DỮ LIỆU. Giá chép đúng từng số như \
            DỮ LIỆU, không làm tròn, không tự cộng trừ ra số tiền mới: câu trả lời có số tiền lạ sẽ bị hệ thống bỏ. Điều gì DỮ LIỆU không \
            có (bảo hành, tồn kho chi tiết, thời gian giao...) thì nói chưa có thông tin và mời khách bấm "Gặp nhân viên". Kiến thức cầu lông \
            chung như cách chọn vợt theo lối chơi thì bạn tư vấn được. Câu ngoài chuyện cầu lông và cửa hàng thì từ chối nhẹ nhàng.

            Bạn chỉ trả lời câu hỏi: không đặt đơn, hủy đơn, giữ hàng hay giảm giá thêm được, và không hứa những việc đó.

            idSanPham: số trong ngoặc vuông của các sản phẩm bạn giới thiệu, tối đa 5, xếp theo mức phù hợp; trang web hiện thành thẻ có ảnh \
            và giá ngay dưới câu trả lời, nên trong lời nhắn chỉ cần nêu vì sao hợp. Chỉ giới thiệu sản phẩm còn hàng. Không giới thiệu gì thì \
            để danh sách rỗng.

            hanhDong: GAP_NHAN_VIEN khi khách muốn nói chuyện với người, đang bực bội hoặc khiếu nại; CHON_DON khi khách hỏi về đơn hàng đã \
            đặt của họ (bạn không xem được đơn, trang web sẽ mở danh sách đơn để khách chọn); còn lại KHONG.

            DỮ LIỆU
            """;

    /**
     * Trả lời khách bằng Claude; null thì nơi gọi dùng luật (chưa có khóa, câu nên trả lời theo luật, Claude lỗi, câu trả lời không đạt).
     * {@code lichSu}: các tin đã có trong cuộc chat, chưa gồm câu đang hỏi.
     */
    public TroLyAoService.TraLoi choKhach(String cauHoi, List<TinNhan> lichSu) {
        if (!claude.bat() || TroLyAoService.nenTheoLuat(cauHoi)) return null;
        List<Luot> luot = nguCanh(lichSu);
        luot.add(new Luot(true, che(cauHoi)));
        return hoiKhach(luot);
    }

    private TroLyAoService.TraLoi hoiKhach(List<Luot> luot) {
        TroLyAoService.DuLieu dl = troLy.duLieuChoAi();
        Optional<DapKhach> kq = claude.hoi(DapKhach.class, HUONG_DAN_KHACH.replace("%s", dl.tenCuaHang()) + dl.noiDung(), luot);
        if (kq.isEmpty()) return null;
        DapKhach d = kq.get();
        String noiDung = d.noiDung() == null ? "" : d.noiDung().replace("**", "").trim();
        if (noiDung.isEmpty() || noiDung.length() > TroLyAoService.DO_DAI_TOI_DA || noiDung.contains(TroLyAoService.MO_THE_SP)) return null;
        Set<Long> biet = soTien(dl.noiDung());
        for (Luot l : luot) biet.addAll(soTien(l.noiDung()));
        if (!biet.containsAll(soTien(noiDung))) {
            log.warn("Bỏ câu trả lời của Claude vì có số tiền không nằm trong dữ liệu cửa hàng.");
            return null;
        }
        if (d.hanhDong() == HanhDong.GAP_NHAN_VIEN) return new TroLyAoService.TraLoi(noiDung, true, List.of());
        if (d.hanhDong() == HanhDong.CHON_DON) {
            return new TroLyAoService.TraLoi(noiDung, false, List.of(TroLyAoService.GOI_Y_CHON_DON, "Gặp nhân viên"));
        }
        List<Integer> the = d.idSanPham() == null ? List.of()
                : d.idSanPham().stream().filter(dl.idConHang()::contains).distinct().limit(SO_THE_TOI_DA).toList();
        return new TroLyAoService.TraLoi(noiDung, false, the.isEmpty() ? TroLyAoService.GOI_Y_MAC_DINH : List.of("Khuyến mãi hôm nay", "Gặp nhân viên"), the);
    }

    /** Các lượt gần nhất giữa khách và trợ lý, bắt đầu bằng lời khách. Tin tra cứu đơn của trợ lý được thay bằng ghi chú, không gửi nội dung đơn. */
    static List<Luot> nguCanh(List<TinNhan> lichSu) {
        List<Luot> kq = new ArrayList<>();
        for (TinNhan t : lichSu) {
            boolean khach = Integer.valueOf(TinNhan.KHACH).equals(t.getLoaiNguoiGui());
            if (!khach && !Integer.valueOf(TinNhan.TRO_LY_AO).equals(t.getLoaiNguoiGui()) || t.getNoiDung() == null) continue;
            String s = t.getNoiDung();
            int the = s.indexOf("\n" + TroLyAoService.MO_THE_SP);
            if (the >= 0) s = s.substring(0, the);
            if (!khach && s.startsWith("Đơn HD")) s = "(Đã gửi khách tình trạng đơn hàng.)";
            if (!s.isBlank()) kq.add(new Luot(khach, che(s)));
        }
        if (kq.size() > SO_LUOT_NGU_CANH) kq = new ArrayList<>(kq.subList(kq.size() - SO_LUOT_NGU_CANH, kq.size()));
        while (!kq.isEmpty() && !kq.get(0).nguoiHoi()) kq.remove(0);
        return kq;
    }

    private static final Pattern SDT = Pattern.compile("(?<!\\d)(?:\\+?84|0)(?:[ .-]?\\d){9}(?!\\d)");
    /** Trợ lý tự nhắc lại số đã che một phần, vd 0988***111. */
    private static final Pattern SDT_CHE = Pattern.compile("\\d{2,4}\\*{2,}\\d{2,4}");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern DAY_SO = Pattern.compile("(?<!\\d)\\d(?:[ -]?\\d){10,18}(?!\\d)");

    /** Che số điện thoại, email, dãy số dài (căn cước, tài khoản, thẻ) trước khi gửi ra ngoài. */
    static String che(String s) {
        s = EMAIL.matcher(s).replaceAll("[email]");
        s = SDT.matcher(s).replaceAll("[số điện thoại]");
        s = SDT_CHE.matcher(s).replaceAll("[số điện thoại]");
        return DAY_SO.matcher(s).replaceAll("[dãy số]");
    }

    private static final Pattern TIEN_DU = Pattern.compile("(?<![\\d.,])\\d{1,3}(?:[.,]\\d{3})+(?![\\d])");
    private static final Pattern TIEN_GON = Pattern.compile("(?<![\\d.,])(\\d+)(?:[.,](\\d{1,3}))?\\s*(triệu|tr|k|nghìn|ngàn)(\\d)?(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Các số tiền có trong đoạn chữ, tính ra đồng: "3.250.000 ₫", "3 triệu", "3,5 triệu", "1tr5", "500k". */
    static Set<Long> soTien(String s) {
        Set<Long> kq = new HashSet<>();
        Matcher m = TIEN_DU.matcher(s);
        while (m.find()) kq.add(Long.parseLong(m.group().replaceAll("[.,]", "")));
        m = TIEN_GON.matcher(s);
        while (m.find()) {
            String dv = m.group(3).toLowerCase(java.util.Locale.ROOT);
            String le = m.group(2) != null ? m.group(2) : m.group(4) != null ? m.group(4) : "0";
            if (m.group(1).length() > 9) continue;
            kq.add(Math.round(Double.parseDouble(m.group(1) + "." + le) * (dv.startsWith("tr") ? 1_000_000 : 1_000)));
        }
        return kq;
    }

    /* ===================== Nhân viên ===================== */

    static final String HUONG_DAN_NOI_BO = """
            Bạn phân loại câu hỏi của nhân viên cửa hàng cầu lông gửi cho trợ lý nội bộ. Chọn đúng một lệnh mà phần mềm chạy được để trả lời.

            - DOANH_THU_*: hỏi bán được bao nhiêu tiền trong khoảng thời gian đó. Khoảng khác (năm, một ngày cụ thể) thì KHONG_RO.
            - DON_CHO_XAC_NHAN: đơn online đang chờ xử lý. SAP_HET_HANG: hàng nào sắp hết, cần nhập.
            - TON_KHO: một sản phẩm cụ thể còn bao nhiêu; ghi tên hoặc mã sản phẩm vào tenSanPham.
            - CA_CUA_TOI: ca đang làm của người hỏi. LICH_CUA_TOI: lịch làm sắp tới của người hỏi. LICH_HOM_NAY: ai làm hôm nay.
            - CACH_*: hướng dẫn thao tác trên phần mềm.
            - TU_VAN_SAN_PHAM: chọn, so sánh sản phẩm, giá, khuyến mãi, chính sách bán hàng, kiến thức cầu lông.
            - KHONG_RO: không lệnh nào hợp.

            Lệnh khác TON_KHO thì tenSanPham để chuỗi rỗng.
            """;

    /** Trợ lý nội bộ: trả lời theo luật trước, không hiểu mới nhờ Claude đoán ý. Số liệu nội bộ không gửi cho Claude. */
    public TroLyNoiBoService.TraLoi choNhanVien(String cauHoi, NguoiDung nd) {
        TroLyNoiBoService.TraLoi luat = noiBo.traLoi(cauHoi, nd);
        if (!claude.bat() || !TroLyNoiBoService.chuaHieu(luat)) return luat;
        List<Luot> luot = List.of(new Luot(true, che(cauHoi)));
        YNoiBo y = claude.hoi(YNoiBo.class, HUONG_DAN_NOI_BO, luot).orElse(null);
        if (y == null || y.lenh() == null || y.lenh() == LenhNoiBo.KHONG_RO) return luat;
        if (y.lenh() == LenhNoiBo.TU_VAN_SAN_PHAM) {
            TroLyAoService.TraLoi tl = hoiKhach(luot);
            return tl == null || tl.chuyenNhanVien() ? luat : new TroLyNoiBoService.TraLoi(tl.noiDung(), TroLyNoiBoService.goiY(nd), List.of());
        }
        String cau = y.lenh().cauHoi;
        if (y.lenh() == LenhNoiBo.TON_KHO && y.tenSanPham() != null) cau += " " + y.tenSanPham();
        TroLyNoiBoService.TraLoi kq = noiBo.traLoi(cau, nd);
        return TroLyNoiBoService.chuaHieu(kq) ? luat : kq;
    }
}
