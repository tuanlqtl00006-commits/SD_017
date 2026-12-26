package com.footstyle.demo.controller;

import com.footstyle.demo.service.GhnClient;
import com.footstyle.demo.service.GhnService;
import com.footstyle.demo.service.GhnTheoDoi;
import com.footstyle.demo.service.HoaDonService;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** Giao Hàng Nhanh: gửi đơn, lấy trạng thái (nhân viên trong ca), GHN gọi về (công khai), trạng thái kết nối (quản lý). */
@RestController
@RequiredArgsConstructor
public class GhnController {

    private final GhnClient ghn;
    private final GhnService service;
    private final GhnTheoDoi theoDoi;
    private final HoaDonService hoaDonService;

    @PostMapping("/api/hoa-don/{id}/gui-ghn")
    public Map<String, Object> gui(@PathVariable Integer id) {
        return service.guiDon(id);
    }

    @PostMapping("/api/hoa-don/{id}/cap-nhat-ghn")
    public Map<String, Object> capNhat(@PathVariable Integer id) {
        service.capNhat(id);
        return hoaDonService.getChiTietHoaDon(id);
    }

    @PostMapping("/api/hoa-don/{id}/huy-ghn")
    public Map<String, Object> huy(@PathVariable Integer id) {
        return service.huyVanDon(id);
    }

    /** Khai địa chỉ này ở trang Webhook của GHN. Lỗi mạng khi hỏi lại GHN thì trả 502 để GHN tự gọi lại sau. */
    @PostMapping("/api/cua-hang/webhook/ghn")
    public Map<String, Object> webhook(@RequestBody Map<String, Object> tin) {
        Object ma = tin.get("OrderCode");
        Object don = tin.get("ClientOrderCode");
        return Map.of("nhan", theoDoi.ghnGoiVe(ma == null ? null : ma.toString(), don == null ? null : don.toString()));
    }

    @GetMapping("/api/cai-dat/ghn")
    public Map<String, Object> trangThai() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bat", ghn.bat());
        m.put("moiTruongThu", ghn.moiTruongThu());
        return m;
    }

    /** Hỏi danh sách tỉnh để thử token và ShopId, không tạo đơn. */
    @GetMapping("/api/cai-dat/ghn/thu")
    public Map<String, Object> thu() {
        return Map.of("soTinh", ghn.thu());
    }
}
