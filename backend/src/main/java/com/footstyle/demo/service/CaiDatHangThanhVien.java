package com.footstyle.demo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.exception.LoiForm;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Cài đặt hạng thành viên (Cài đặt → Hạng thành viên): mức chi tiêu để lên hạng và ưu đãi của từng hạng.
 * Lưu ở tệp {@code <app.cai-dat-dir>/hang-thanh-vien.json} như cài đặt vận chuyển (CSDL không có bảng cài đặt, không đổi SQL).
 * Số hạng cố định (Bạc, Vàng, Kim cương); khách chưa đạt Bạc là "Thành viên", không có ưu đãi.
 */
@Component
public class CaiDatHangThanhVien {

    private static final Logger log = LoggerFactory.getLogger(CaiDatHangThanhVien.class);

    /** Hạng của khách chưa đạt mức Bạc. */
    public static final String MA_CO_BAN = "THANH_VIEN";
    public static final String TEN_CO_BAN = "Thành viên";
    static final int HAN_TOI_DA_NGAY = 365;

    /** Một hạng: chi tiêu từ tuTien trở lên; ưu đãi giảm phanTram %, tối đa giamToiDa, cho đơn từ donToiThieu. */
    public record Hang(String ma, String ten, long tuTien, long phanTram, long giamToiDa, long donToiThieu) {
    }

    /**
     * hang xếp từ thấp tới cao; soNgayHan: phiếu ưu đãi dùng được bao nhiêu ngày kể từ lúc tặng;
     * tuTang: hệ thống tự tặng phiếu mỗi tháng (xem {@link HangThanhVienTuDong}), mặc định tắt vì có gửi thư cho khách;
     * xet12Thang: xét hạng theo chi tiêu 12 tháng gần nhất (tắt = tính từ trước tới nay);
     * giaTriDiem: 1 điểm đổi được bao nhiêu đồng phiếu giảm giá, 0 = không cho đổi điểm.
     */
    public record CaiDat(boolean bat, int soNgayHan, List<Hang> hang, boolean tuTang, boolean xet12Thang, long giaTriDiem) {
    }

    /** Dữ liệu một hạng do màn cài đặt gửi lên (null = chưa nhập). */
    public record HangRequest(String ma, Long tuTien, Long phanTram, Long giamToiDa, Long donToiThieu) {
    }

    static final CaiDat MAC_DINH = new CaiDat(true, 30, List.of(
            new Hang("BAC", "Bạc", 5_000_000L, 3, 100_000L, 500_000L),
            new Hang("VANG", "Vàng", 15_000_000L, 5, 200_000L, 500_000L),
            new Hang("KIMCUONG", "Kim cương", 30_000_000L, 8, 400_000L, 500_000L)), false, false, 100L);

    /** 1 điểm = 10.000 ₫ chi tiêu, nên 1.000 ₫ / điểm đã là hoàn lại 10%: không cho đặt cao hơn. */
    static final long GIA_TRI_DIEM_TOI_DA = 1_000L;

    private final ObjectMapper json = new ObjectMapper();
    private final Path tep;
    private volatile CaiDat hienTai;
    private volatile String capNhatLuc;

    @Autowired
    public CaiDatHangThanhVien(@Value("${app.cai-dat-dir:cai-dat}") String thuMuc) {
        this.tep = Path.of(thuMuc == null || thuMuc.isBlank() ? "cai-dat" : thuMuc.trim()).resolve("hang-thanh-vien.json");
        this.hienTai = docTep();
    }

    private CaiDatHangThanhVien(CaiDat coDinh) {
        this.tep = null;
        this.hienTai = coDinh;
    }

    /** Chỉ giữ trong bộ nhớ, không đọc / ghi tệp (dùng cho test). */
    static CaiDatHangThanhVien trongBoNho(CaiDat c) {
        return new CaiDatHangThanhVien(c);
    }

    public CaiDat lay() {
        return hienTai;
    }

    public String capNhatLuc() {
        return capNhatLuc;
    }

    /** Tệp thiếu / sai chỗ nào (kể cả sửa tay thành số vô lý) thì dùng mặc định cho cả bộ, không ghép nửa cũ nửa mới. */
    private CaiDat docTep() {
        try {
            if (!Files.isRegularFile(tep)) return MAC_DINH;
            JsonNode n = json.readTree(tep.toFile());
            List<HangRequest> ds = new ArrayList<>();
            for (JsonNode h : n.path("hang")) {
                ds.add(new HangRequest(h.path("ma").asText(""), so(h, "tuTien"), so(h, "phanTram"), so(h, "giamToiDa"), so(h, "donToiThieu")));
            }
            LoiForm loi = new LoiForm();
            CaiDat c = kiemTra(n.path("bat").asBoolean(true), n.path("soNgayHan").asInt(0), ds, n.path("tuTang").asBoolean(false),
                    n.path("xet12Thang").asBoolean(MAC_DINH.xet12Thang()), n.has("giaTriDiem") ? so(n, "giaTriDiem") : (Long) MAC_DINH.giaTriDiem(), loi);
            if (loi.coLoi()) {
                log.warn("Cài đặt hạng thành viên ở {} không hợp lệ ({}), dùng mặc định.", tep, loi.loiDauTien());
                return MAC_DINH;
            }
            String luc = n.path("capNhatLuc").asText("");
            capNhatLuc = luc.isBlank() ? null : luc;
            return c;
        } catch (IOException | RuntimeException e) {
            log.warn("Không đọc được cài đặt hạng thành viên ở {}, dùng mặc định: {}", tep, e.getMessage());
            return MAC_DINH;
        }
    }

    private static Long so(JsonNode n, String o) {
        return n.path(o).isIntegralNumber() ? n.path(o).asLong() : null;
    }

    /** Tên ô lỗi: "BAC.tuTien", "VANG.phanTram"..., "soNgayHan". Giới hạn số tiền giống form phiếu giảm giá vì ưu đãi phát bằng phiếu. */
    private static CaiDat kiemTra(boolean bat, Integer soNgayHan, List<HangRequest> ds, boolean tuTang, boolean xet12Thang,
                                   Long giaTriDiem, LoiForm loi) {
        if (giaTriDiem == null || giaTriDiem < 0 || giaTriDiem > GIA_TRI_DIEM_TOI_DA || giaTriDiem % 10 != 0) {
            loi.them("giaTriDiem", "Mỗi điểm đổi được từ 0 đến 1.000 ₫, chia hết cho 10 (0 là không cho đổi điểm).");
        }
        if (soNgayHan == null || soNgayHan < 1 || soNgayHan > HAN_TOI_DA_NGAY) {
            loi.them("soNgayHan", "Hạn dùng phiếu từ 1 đến " + HAN_TOI_DA_NGAY + " ngày.");
        }
        List<Hang> kq = new ArrayList<>();
        Long mucTruoc = null;
        String tenTruoc = null;
        for (Hang goc : MAC_DINH.hang()) {
            HangRequest r = ds == null ? null : ds.stream().filter(x -> x != null && goc.ma().equals(x.ma())).findFirst().orElse(null);
            Long tu = r == null ? null : r.tuTien();
            Long pt = r == null ? null : r.phanTram();
            Long toiDa = r == null ? null : r.giamToiDa();
            Long toiThieu = r == null ? null : r.donToiThieu();
            String o = goc.ma() + ".";
            if (tu == null || tu < 1) loi.them(o + "tuTien", "Nhập mức chi tiêu lớn hơn 0.");
            else if (tu > CaiDatVanChuyenService.NGUONG_TOI_DA) loi.them(o + "tuTien", "Số tiền quá lớn.");
            else if (mucTruoc != null && tu <= mucTruoc) loi.them(o + "tuTien", "Phải lớn hơn mức của hạng " + tenTruoc + ".");
            if (pt == null || pt < 1 || pt > 100) loi.them(o + "phanTram", "Phần trăm giảm từ 1 đến 100.");
            if (toiDa == null || toiDa < 1000) loi.them(o + "giamToiDa", "Giảm tối đa từ 1.000 ₫.");
            else if (toiDa > PhieuGiamGiaService.TIEN_GIAM_TOI_DA) loi.them(o + "giamToiDa", "Giảm tối đa không quá 100.000.000 ₫.");
            if (toiThieu == null || toiThieu < 0) loi.them(o + "donToiThieu", "Nhập đơn tối thiểu (0 nếu không yêu cầu).");
            else if (toiThieu > PhieuGiamGiaService.DON_TOI_THIEU_TOI_DA) loi.them(o + "donToiThieu", "Đơn tối thiểu không quá 1.000.000.000 ₫.");
            else if (toiThieu > 0 && toiDa != null && toiDa > toiThieu) loi.them(o + "giamToiDa", "Giảm tối đa không được lớn hơn đơn tối thiểu.");
            if (tu != null) {
                mucTruoc = tu;
                tenTruoc = goc.ten();
            }
            if (!loi.coLoi()) kq.add(new Hang(goc.ma(), goc.ten(), tu, pt, toiDa, toiThieu));
        }
        return loi.coLoi() ? null : new CaiDat(bat, soNgayHan, List.copyOf(kq), tuTang, xet12Thang, giaTriDiem);
    }

    /** Lưu cài đặt; ghi tệp xong mới đổi giá trị đang dùng (ghi lỗi thì cài đặt cũ vẫn nguyên). */
    public CaiDat luu(Boolean bat, Integer soNgayHan, List<HangRequest> ds) {
        return luu(bat, soNgayHan, ds, null);
    }

    public CaiDat luu(Boolean bat, Integer soNgayHan, List<HangRequest> ds, Boolean tuTang) {
        return luu(bat, soNgayHan, ds, tuTang, null, null);
    }

    /** tuTang, xet12Thang, giaTriDiem null (bên gọi không gửi) thì giữ như đang đặt. */
    public synchronized CaiDat luu(Boolean bat, Integer soNgayHan, List<HangRequest> ds, Boolean tuTang, Boolean xet12Thang, Long giaTriDiem) {
        LoiForm loi = new LoiForm();
        if (bat == null) loi.them("bat", "Vui lòng chọn bật hoặc tắt hạng thành viên.");
        CaiDat moi = kiemTra(Boolean.TRUE.equals(bat), soNgayHan, ds, tuTang == null ? hienTai.tuTang() : tuTang,
                xet12Thang == null ? hienTai.xet12Thang() : xet12Thang, giaTriDiem == null ? (Long) hienTai.giaTriDiem() : giaTriDiem, loi);
        loi.nemNeuCoLoi();
        String luc = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
        if (tep != null) ghiTep(moi, luc);
        hienTai = moi;
        capNhatLuc = luc;
        return moi;
    }

    private void ghiTep(CaiDat c, String luc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bat", c.bat());
        m.put("soNgayHan", c.soNgayHan());
        m.put("hang", c.hang());
        m.put("tuTang", c.tuTang());
        m.put("xet12Thang", c.xet12Thang());
        m.put("giaTriDiem", c.giaTriDiem());
        m.put("capNhatLuc", luc);
        try {
            Path thuMuc = tep.toAbsolutePath().getParent();
            Files.createDirectories(thuMuc);
            Path tam = thuMuc.resolve("hang-thanh-vien.json.tmp"); // ghi tệp tạm rồi đổi tên: không bao giờ còn tệp ghi dở
            json.writerWithDefaultPrettyPrinter().writeValue(tam.toFile(), m);
            Files.move(tam, tep.toAbsolutePath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Không ghi được tệp cài đặt hạng thành viên {}", tep, e);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Không lưu được cài đặt hạng thành viên. Vui lòng thử lại.");
        }
    }
}
