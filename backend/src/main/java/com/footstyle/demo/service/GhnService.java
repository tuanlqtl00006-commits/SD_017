package com.footstyle.demo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.footstyle.demo.dto.HoaDonTrangThaiRequest;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.HoaDonChiTiet;
import com.footstyle.demo.entity.LichSuHoaDon;
import com.footstyle.demo.entity.LichSuThanhToan;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonChiTietRepository;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.LichSuHoaDonRepository;
import com.footstyle.demo.repository.LichSuThanhToanRepository;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đưa đơn giao hàng sang Giao Hàng Nhanh và kéo trạng thái của GHN về đơn.
 * <ul>
 *   <li>Gửi khi đơn Đã xác nhận hoặc Chờ giao hàng; gửi xong đơn sang Chờ giao hàng.</li>
 *   <li>GHN đã lấy hàng -> Đang giao hàng; giao xong -> Đã giao hàng. Tiền COD vẫn phải do nhân viên xác nhận khi GHN chuyển trả.</li>
 *   <li>GHN hoàn hàng về tới cửa hàng -> Giao hàng thất bại, để nhân viên giao lại hoặc hủy (hủy thì cộng lại kho).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class GhnService {

    static final long COD_TOI_DA = 50_000_000L;
    static final int CAN_NANG_TOI_DA = 20_000; // dịch vụ hàng nhẹ của GHN: dưới 20 kg
    static final String NGUOI = "Giao Hàng Nhanh";
    private static final DateTimeFormatter LUC_TAO = DateTimeFormatter.ofPattern("yyMMddHHmm");

    private final GhnClient ghn;
    private final HoaDonRepository hoaDonRepo;
    private final HoaDonChiTietRepository chiTietRepo;
    private final LichSuHoaDonRepository lichSuRepo;
    private final LichSuThanhToanRepository thanhToanRepo;
    private final HoaDonService hoaDonService;

    // Cân nặng, kích thước gói: hệ thống chưa lưu theo sản phẩm nên dùng số ước lượng cho hộp vợt, chỉnh ở ghn.properties
    @Value("${app.ghn.can-nang-moi-mon:500}")
    int canNangMoiMon = 500;
    @Value("${app.ghn.dai:70}")
    int dai = 70;
    @Value("${app.ghn.rong:25}")
    int rong = 25;
    @Value("${app.ghn.cao:10}")
    int cao = 10;
    @Value("${app.ghn.xem-hang:CHOXEMHANGKHONGTHU}")
    String xemHang = "CHOXEMHANGKHONGTHU";

    static boolean duocGui(HoaDon hd, VanDonGhn vanDon) {
        Integer tt = hd.getTrangThai();
        return Integer.valueOf(HoaDon.GIAO_HANG).equals(hd.getLoaiDon())
                && (Integer.valueOf(HoaDon.DA_XAC_NHAN).equals(tt) || Integer.valueOf(HoaDon.CHO_LAY_HANG).equals(tt))
                && (vanDon == null || VanDonGhn.HUY.equals(vanDon.trangThai()));
    }

    private KhoChiNhanh kho;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setKho(KhoChiNhanh kho) {
        this.kho = kho;
    }

    @Transactional
    public Map<String, Object> guiDon(Integer id) {
        NguoiDung nd = XacThuc.nhanVien();
        HoaDon hd = hoaDonRepo.khoaTheoId(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        List<LichSuHoaDon> lichSu = lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(id);
        VanDonGhn cu = VanDonGhn.tu(lichSu, ghn);
        if (cu != null && !VanDonGhn.HUY.equals(cu.trangThai())) throw ApiException.conflict("Đơn đã có vận đơn GHN " + cu.ma() + ".");
        if (!duocGui(hd, cu)) throw ApiException.conflict("Chỉ gửi GHN đơn giao hàng đang \"Đã xác nhận\" hoặc \"Chờ giao hàng\".");

        if (kho != null && kho.cuaHoaDon(id) != null) {
            throw ApiException.conflict("GHN tới lấy hàng ở cửa hàng chính, còn đơn này xuất từ " + kho.ten(kho.cuaHoaDon(id)) + ". Bạn tạo vận đơn trên trang của GHN.");
        }

        JsonNode kq = ghn.taoDon(noiDung(hd, VanDonGhn.soLanGui(lichSu)));
        String ma = kq.path("order_code").asText("");
        if (ma.isBlank()) throw ApiException.conflict("Giao Hàng Nhanh không trả về mã vận đơn, bạn thử lại.");
        String phi = kq.path("total_fee").asLong(0) > 0 ? ". Phí GHN thu cửa hàng: " + tien(kq.path("total_fee").asLong()) : "";
        ghiLichSu(hd, VanDonGhn.GUI, "Mã vận đơn: " + ma + phi, nd.hoTen() == null ? "Nhân viên" : nd.hoTen());
        hd.setDonViVanChuyen(NGUOI);
        hoaDonRepo.save(hd);
        if (hd.getTrangThai() == HoaDon.DA_XAC_NHAN) {
            hoaDonService.doiTrangThai(id, new HoaDonTrangThaiRequest(HoaDon.CHO_LAY_HANG, "Đã gửi Giao Hàng Nhanh, chờ lấy hàng", nd.hoTen()));
        }
        return hoaDonService.getChiTietHoaDon(id);
    }

    /** Hủy vận đơn bên GHN khi chưa lấy hàng; đơn giữ nguyên Chờ giao hàng để gửi lại hoặc giao cách khác. */
    @Transactional
    public Map<String, Object> huyVanDon(Integer id) {
        XacThuc.nhanVien();
        hoaDonRepo.khoaTheoId(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        VanDonGhn v = VanDonGhn.tu(lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(id), ghn);
        if (v == null || !v.huyDuoc()) throw ApiException.conflict("Chỉ hủy được vận đơn khi GHN chưa lấy hàng.");
        ghn.huy(v.ma());
        capNhat(id); // đọc lại từ GHN chứ không tự ghi là đã hủy
        VanDonGhn sau = VanDonGhn.tu(lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(id), ghn);
        if (!VanDonGhn.HUY.equals(sau.trangThai())) throw ApiException.conflict("GHN chưa hủy được vận đơn " + v.ma() + ", bạn thử lại hoặc hủy trên trang của GHN.");
        return hoaDonService.getChiTietHoaDon(id);
    }

    /** Hỏi GHN trạng thái mới nhất và đổi đơn theo. true: có thay đổi. */
    @Transactional
    public boolean capNhat(Integer id) {
        HoaDon hd = hoaDonRepo.khoaTheoId(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn."));
        VanDonGhn v = VanDonGhn.tu(lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(id), ghn);
        if (v == null) throw ApiException.conflict("Đơn chưa gửi Giao Hàng Nhanh.");
        if (v.ketThuc()) return false;
        String moi = ghn.chiTiet(v.ma()).path("status").asText("");
        if (moi.isBlank() || moi.equals(v.trangThai())) return false;
        ghiLichSu(hd, VanDonGhn.CAP_NHAT, VanDonGhn.moTaCapNhat(moi), NGUOI);
        doiTheo(hd, VanDonGhn.trangThaiDon(moi), VanDonGhn.ten(moi));
        return true;
    }

    /** Đi từng bước đúng luồng đơn (mỗi bước ghi lịch sử, gửi thư như khi nhân viên bấm). Đơn đã đi xa hơn hoặc đã kết thúc thì không kéo lùi. */
    private void doiTheo(HoaDon hd, Integer dich, String lyDo) {
        if (dich == null || hd.getTrangThai() == null) return;
        int tt = hd.getTrangThai();
        if (tt < HoaDon.DA_XAC_NHAN || tt > HoaDon.DANG_GIAO) return;
        int toi = dich == HoaDon.GIAO_THAT_BAI ? HoaDon.DANG_GIAO : dich;
        for (int b = tt + 1; b <= toi; b++) hoaDonService.doiTrangThai(hd.getId(), new HoaDonTrangThaiRequest(b, "GHN: " + lyDo, NGUOI));
        if (dich == HoaDon.GIAO_THAT_BAI) {
            hd.setTrangThai(HoaDon.GIAO_THAT_BAI);
            hd.setNgayCapNhat(LocalDateTime.now());
            hoaDonRepo.save(hd);
            ghiLichSu(hd, HoaDonLuongTrangThai.ten(HoaDon.GIAO_THAT_BAI), "GHN: " + lyDo, NGUOI);
        }
    }

    private void ghiLichSu(HoaDon hd, String hanhDong, String moTa, String nguoi) {
        LichSuHoaDon ls = new LichSuHoaDon();
        ls.setHoaDon(hd);
        ls.setHanhDong(hanhDong);
        ls.setNguoiThaoTac(nguoi);
        ls.setThoiGian(LocalDateTime.now());
        ls.setMoTa(moTa);
        lichSuRepo.save(ls);
    }

    /** Nội dung tạo đơn. Người gửi để trống: GHN lấy địa chỉ của cửa hàng đã khai trên tài khoản. */
    Map<String, Object> noiDung(HoaDon hd, long lanGui) {
        String[] dc = tachDiaChi(hd.getDiaChiGiaoHang());
        String[] ghnDc = ghn.diaChi(dc[1], dc[2]);
        List<Map<String, Object>> mon = new ArrayList<>();
        int tongSl = 0;
        for (HoaDonChiTiet c : chiTietRepo.findByHoaDon_IdOrderByIdAsc(hd.getId())) {
            SanPhamChiTiet b = c.getSanPhamChiTiet();
            int sl = c.getSoLuong() == null ? 0 : c.getSoLuong();
            tongSl += sl;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", b != null && b.getSanPham() != null ? b.getSanPham().getTenSanPham() : "Sản phẩm");
            m.put("code", b == null ? "" : b.getMaSpct());
            m.put("quantity", sl);
            m.put("price", c.getDonGia() == null ? 0 : c.getDonGia().longValue());
            mon.add(m);
        }
        long canNang = (long) canNangMoiMon * Math.max(1, tongSl);
        if (canNang >= CAN_NANG_TOI_DA) throw ApiException.conflict("Đơn ước tính từ 20 kg trở lên, bạn tạo vận đơn hàng nặng trên trang của GHN.");
        long daTra = 0;
        for (LichSuThanhToan t : thanhToanRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId())) {
            if (Integer.valueOf(LichSuThanhToan.DA_THANH_TOAN).equals(t.getTrangThai()) && t.getSoTien() != null) daTra += t.getSoTien().longValue();
        }
        long cod = Math.max(0, (hd.getThanhTien() == null ? 0 : hd.getThanhTien().longValue()) - daTra);
        if (cod > COD_TOI_DA) throw ApiException.conflict("GHN chỉ thu hộ tối đa " + tien(COD_TOI_DA) + " mỗi đơn, đơn này cần thu " + tien(cod) + ".");

        Map<String, Object> d = new LinkedHashMap<>();
        // Mã riêng của đơn: bấm lại sau khi mất mạng thì GHN trả về vận đơn đã tạo, không tạo hai lần. Kèm giờ đặt vì máy khác có thể trùng mã HD
        d.put("client_order_code", hd.getMaHoaDon() + "-" + (hd.getNgayTao() == null ? "0" : hd.getNgayTao().format(LUC_TAO)) + (lanGui > 0 ? "-" + (lanGui + 1) : ""));
        d.put("to_name", hd.getHoTenNguoiNhan());
        d.put("to_phone", hd.getSdtNguoiNhan());
        d.put("to_address", dc[0]);
        d.put("to_ward_name", ghnDc[0]);
        d.put("to_province_name", ghnDc[1]);
        d.put("is_new_to_address", true);
        d.put("weight", canNang);
        d.put("length", dai);
        d.put("width", rong);
        d.put("height", cao);
        d.put("service_type_id", 2);
        d.put("payment_type_id", 1); // cửa hàng trả phí GHN: phí giao khách trả đã nằm trong tổng đơn
        d.put("required_note", xemHang);
        d.put("cod_amount", cod);
        d.put("note", hd.getGhiChu() == null ? "" : hd.getGhiChu());
        d.put("items", mon);
        return d;
    }

    /** "số nhà, đường, Phường X, Tỉnh Y" -> {số nhà đường, phường, tỉnh}. */
    static String[] tachDiaChi(String diaChi) {
        String[] p = diaChi == null ? new String[0] : diaChi.split("\\s*,\\s*");
        if (p.length < 3) throw ApiException.conflict("Địa chỉ nhận hàng thiếu số nhà, phường / xã hoặc tỉnh / thành, chưa gửi GHN được.");
        return new String[] {String.join(", ", List.of(p).subList(0, p.length - 2)), p[p.length - 2], p[p.length - 1]};
    }

    private static String tien(long so) {
        return GiaoCaService.dinhDangTien(BigDecimal.valueOf(so));
    }
}
