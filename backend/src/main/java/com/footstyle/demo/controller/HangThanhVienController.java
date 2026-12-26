package com.footstyle.demo.controller;

import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import com.footstyle.demo.service.CaiDatHangThanhVien;
import com.footstyle.demo.service.HangThanhVienService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hạng thành viên. Quyền theo gốc đường dẫn sẵn có (PhanQuyen): /api/khach-hang nhân viên xem được, /api/khach là của chính khách
 * đang đăng nhập, /api/cai-dat chỉ quản lý.
 */
@RestController
@RequiredArgsConstructor
public class HangThanhVienController {

    private final HangThanhVienService service;
    private final CaiDatHangThanhVien caiDat;

    public record CaiDatRequest(Boolean bat, Integer soNgayHan, List<CaiDatHangThanhVien.HangRequest> hang, Boolean tuTang,
                                Boolean xet12Thang, Long giaTriDiem) {
    }

    public record DoiDiemRequest(Integer diem) {
    }

    @GetMapping("/api/khach-hang/hang-thanh-vien")
    public Map<String, Object> tatCa() {
        return service.tatCa();
    }

    private static Integer idKhachHienTai() {
        NguoiDung nd = XacThuc.hienTai()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Bạn chưa đăng nhập.", null, null, null));
        if (!nd.laKhachHang()) throw ApiException.badRequest("Chỉ tài khoản khách hàng mới dùng được chức năng này.");
        return nd.id();
    }

    @GetMapping("/api/khach/hang-thanh-vien")
    public Map<String, Object> cuaToi() {
        return service.cuaKhach(idKhachHienTai());
    }

    /** Khách tự đổi điểm lấy phiếu giảm giá cá nhân. */
    @PostMapping("/api/khach/hang-thanh-vien/doi-diem")
    public Map<String, Object> doiDiem(@RequestBody(required = false) DoiDiemRequest req) {
        return service.doiDiem(idKhachHienTai(), req == null ? null : req.diem());
    }

    @GetMapping("/api/cai-dat/hang-thanh-vien")
    public Map<String, Object> xemCaiDat() {
        return service.xemCaiDat();
    }

    @PutMapping("/api/cai-dat/hang-thanh-vien")
    public Map<String, Object> luuCaiDat(@RequestBody(required = false) CaiDatRequest req) {
        caiDat.luu(req == null ? null : req.bat(), req == null ? null : req.soNgayHan(), req == null ? null : req.hang(),
                req == null ? null : req.tuTang(), req == null ? null : req.xet12Thang(), req == null ? null : req.giaTriDiem());
        return service.xemCaiDat();
    }

    /** Tặng phiếu ưu đãi tháng này cho khách đạt hạng chưa nhận. */
    @PostMapping("/api/cai-dat/hang-thanh-vien/tang-phieu")
    public Map<String, Object> tangPhieu() {
        return service.tangPhieu();
    }
}
