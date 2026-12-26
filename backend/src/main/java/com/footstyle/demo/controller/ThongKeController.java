package com.footstyle.demo.controller;

import com.footstyle.demo.service.GoiYNhapHangService;
import com.footstyle.demo.service.HieuQuaPhieuService;
import com.footstyle.demo.service.KhachLauChuaMuaService;
import com.footstyle.demo.service.ThongKeService;
import com.footstyle.demo.service.ThongKeSoSanhService;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Thống kê giai đoạn 3 (chỉ quản lý - xem PhanQuyen). */
@RestController
@RequestMapping("/api/thong-ke")
public class ThongKeController {

    private final ThongKeService service;
    private final ThongKeSoSanhService soSanh;
    private final GoiYNhapHangService nhapHang;
    private final KhachLauChuaMuaService khachLau;
    private final HieuQuaPhieuService hieuQuaPhieu;

    public ThongKeController(ThongKeService service, ThongKeSoSanhService soSanh, GoiYNhapHangService nhapHang,
                              KhachLauChuaMuaService khachLau, HieuQuaPhieuService hieuQuaPhieu) {
        this.hieuQuaPhieu = hieuQuaPhieu;
        this.khachLau = khachLau;
        this.nhapHang = nhapHang;
        this.service = service;
        this.soSanh = soSanh;
    }

    @GetMapping
    public Map<String, Object> tongHop(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tuNgay,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate denNgay,
                                       @RequestParam(required = false) Integer nguong,
                                       @RequestParam(required = false) Integer idChiNhanh) {
        return service.tongHop(tuNgay, denNgay, nguong, idChiNhanh);
    }

    /** Gợi ý nhập hàng: tính từ số bán trong soNgay ngày gần nhất, đề xuất nhập đủ bán duTru ngày. */
    @GetMapping("/goi-y-nhap-hang")
    public Map<String, Object> goiYNhapHang(@RequestParam(required = false) Integer soNgay, @RequestParam(required = false) Integer duTru) {
        return nhapHang.goiY(soNgay, duTru);
    }

    /** Khách từng mua nhưng đã soNgay ngày chưa mua lại (mặc định 90). */
    @GetMapping("/khach-lau-chua-mua")
    public Map<String, Object> khachLauChuaMua(@RequestParam(required = false) Integer soNgay) {
        return khachLau.danhSach(soNgay);
    }

    /** Từng phiếu giảm giá mang về bao nhiêu đơn, doanh thu; bỏ trống soNgay = từ trước tới nay. */
    @GetMapping("/hieu-qua-phieu")
    public Map<String, Object> hieuQuaPhieu(@RequestParam(required = false) Integer soNgay) {
        return hieuQuaPhieu.hieuQua(soNgay);
    }

    /** So sánh theo tháng / quý / năm: kieu = THANG | QUY | NAM, ky = 2026-10 | 2026-Q4 | 2026 (bỏ trống = kỳ hiện tại). */
    @GetMapping("/so-sanh")
    public Map<String, Object> soSanh(@RequestParam(required = false) String kieu, @RequestParam(required = false) String ky) {
        return soSanh.soSanh(kieu, ky);
    }

    public record GuiEmailRequest(String kieu, String ky, String email, String tieuDe, String ghiChu,
                                  java.util.List<String> dsKy, String thuongHieu, String tuKhoaSp,
                                  String xuHuongSp, String sapXepSp, String sapXepKy) {
    }

    public record LichTuDongRequest(String email, Boolean hangNgay, Boolean hangThang, Boolean hangNam) {
    }

    /** Gửi báo cáo so sánh (bảng + biểu đồ) tới email. */
    @PostMapping("/so-sanh/gui-email")
    public Map<String, Object> guiEmail(@RequestBody(required = false) GuiEmailRequest req) {
        if (req == null) return soSanh.guiEmail(null, null, null);
        return soSanh.guiEmail(req.kieu(), req.ky(), req.email(), req.tieuDe(), req.ghiChu(),
                req.dsKy(), req.thuongHieu(), req.tuKhoaSp(), req.xuHuongSp(), req.sapXepSp(), req.sapXepKy());
    }

    /** Lấy cấu hình lịch gửi báo cáo tự động. */
    @GetMapping("/so-sanh/lich-tu-dong")
    public Map<String, Object> layLichTuDong() {
        return soSanh.layLichTuDong();
    }

    /** Lưu cấu hình lịch gửi báo cáo tự động. */
    @PostMapping("/so-sanh/lich-tu-dong")
    public Map<String, Object> luuLichTuDong(@RequestBody(required = false) LichTuDongRequest req) {
        if (req == null) return soSanh.layLichTuDong();
        return soSanh.luuLichTuDong(req.email(), req.hangNgay(), req.hangThang(), req.hangNam());
    }
}
