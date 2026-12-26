package com.footstyle.demo.controller;

import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import com.footstyle.demo.service.KhachHangService;
import com.footstyle.demo.service.MailService;
import com.footstyle.demo.service.YeuThichService;
import com.footstyle.demo.service.YeuThichService.DanhSach;
import com.footstyle.demo.service.YeuThichService.MonRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Sản phẩm yêu thích của CHÍNH khách đang đăng nhập (id khách lấy từ phiên). */
@RestController
@RequestMapping("/api/khach/yeu-thich")
@RequiredArgsConstructor
public class YeuThichController {

    private final YeuThichService service;
    private final KhachHangService khachHangService;

    private static Integer idKhach() {
        NguoiDung nd = XacThuc.hienTai()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Bạn chưa đăng nhập.", null, null, null));
        if (!nd.laKhachHang()) throw ApiException.badRequest("Chỉ tài khoản khách hàng mới dùng được chức năng này.");
        return nd.id();
    }

    private Map<String, Object> traVe(Integer id, DanhSach d) {
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("baoMail", d.baoMail());
        kq.put("coEmail", MailService.coEmail(khachHangService.layTheoId(id)));
        kq.put("ds", d.ds().stream().map(m -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", m.id());
            x.put("gia", m.gia());
            x.put("het", m.het());
            return x;
        }).toList());
        return kq;
    }

    @GetMapping
    public Map<String, Object> xem() {
        Integer id = idKhach();
        return traVe(id, service.cua(id));
    }

    @PostMapping("/gop")
    public Map<String, Object> gop(@RequestBody(required = false) List<MonRequest> ds) {
        if (ds != null && ds.size() > YeuThichService.TOI_DA) throw ApiException.badRequest("Tối đa " + YeuThichService.TOI_DA + " sản phẩm yêu thích.");
        Integer id = idKhach();
        return traVe(id, service.gop(id, ds));
    }

    @PutMapping("/{idSanPham}")
    public Map<String, Object> them(@PathVariable Integer idSanPham, @RequestBody(required = false) MonRequest m) {
        Integer id = idKhach();
        return traVe(id, service.them(id, new MonRequest(idSanPham, m == null ? null : m.gia(), m == null ? null : m.het())));
    }

    @DeleteMapping("/{idSanPham}")
    public Map<String, Object> bo(@PathVariable Integer idSanPham) {
        Integer id = idKhach();
        return traVe(id, service.bo(id, idSanPham));
    }

    @PutMapping("/bao-mail")
    public Map<String, Object> baoMail(@RequestBody Map<String, Boolean> body) {
        Integer id = idKhach();
        boolean bat = Boolean.TRUE.equals(body.get("bat"));
        if (bat && !MailService.coEmail(khachHangService.layTheoId(id))) {
            throw ApiException.badRequest("Tài khoản chưa có email. Bạn thêm email ở trang Tài khoản trước.");
        }
        return traVe(id, service.datBaoMail(id, bat));
    }
}
