package com.footstyle.demo.controller;

import com.footstyle.demo.service.ChiNhanhService;
import com.footstyle.demo.service.ChuyenHangService;
import com.footstyle.demo.service.ThuLai;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Chi nhánh (nhân viên chỉ xem) và phiếu chuyển hàng (nhân viên nhận được phiếu về chi nhánh của mình). */
@RestController
@RequiredArgsConstructor
public class ChiNhanhController {

    private final ChiNhanhService service;
    private final ChuyenHangService chuyenHang;

    public record ChuyenNhanVienRequest(Integer idChiNhanh) {
    }

    @GetMapping("/api/chi-nhanh")
    public List<Map<String, Object>> danhSach() {
        return service.danhSach();
    }

    @GetMapping("/api/chi-nhanh/cua-toi")
    public Map<String, Object> cuaToi() {
        return service.cuaToi();
    }

    @GetMapping("/api/chi-nhanh/ton-kho")
    public Map<String, Object> tonKho() {
        return service.tonKho();
    }

    @GetMapping("/api/chi-nhanh/nhan-vien")
    public List<Map<String, Object>> nhanVien() {
        return service.nhanVien();
    }

    @PostMapping("/api/chi-nhanh")
    public List<Map<String, Object>> them(@RequestBody(required = false) ChiNhanhService.ChiNhanhRequest req) {
        return ThuLai.khiTrungMa(() -> service.them(req));
    }

    @PutMapping("/api/chi-nhanh/{id}")
    public List<Map<String, Object>> sua(@PathVariable Integer id, @RequestBody(required = false) ChiNhanhService.ChiNhanhRequest req) {
        return service.sua(id, req);
    }

    @PutMapping("/api/chi-nhanh/{id}/trang-thai")
    public List<Map<String, Object>> doiTrangThai(@PathVariable Integer id) {
        return service.doiTrangThai(id);
    }

    @PutMapping("/api/chi-nhanh/nhan-vien/{idNhanVien}")
    public List<Map<String, Object>> chuyenNhanVien(@PathVariable Integer idNhanVien, @RequestBody ChuyenNhanVienRequest req) {
        return service.chuyenNhanVien(idNhanVien, req.idChiNhanh());
    }

    @GetMapping("/api/chuyen-hang")
    public List<Map<String, Object>> dsPhieu() {
        return chuyenHang.danhSach();
    }

    @PostMapping("/api/chuyen-hang")
    public List<Map<String, Object>> lapPhieu(@RequestBody(required = false) ChuyenHangService.LapPhieuRequest req) {
        return ThuLai.khiTrungMa(() -> chuyenHang.lapPhieu(req));
    }

    @PostMapping("/api/chuyen-hang/{id}/nhan")
    public List<Map<String, Object>> nhan(@PathVariable Integer id, @RequestBody(required = false) ChuyenHangService.NhanRequest req) {
        return chuyenHang.nhan(id, req);
    }

    @PostMapping("/api/chuyen-hang/{id}/huy")
    public List<Map<String, Object>> huy(@PathVariable Integer id, @RequestBody(required = false) ChuyenHangService.HuyRequest req) {
        return chuyenHang.huy(id, req);
    }
}
