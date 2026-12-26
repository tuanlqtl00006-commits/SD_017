package com.footstyle.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.footstyle.demo.dto.HoaDonTrangThaiRequest;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.LichSuThanhToan;
import com.footstyle.demo.exception.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** Hai người thao tác cùng một đơn / cùng tạo đơn: kiểm tra lại sau khi khóa, thử lại khi trùng mã. */
class TranhChapDuLieuTest {

    private final HoaDonKhoGia kho = new HoaDonKhoGia();
    private final HoaDonTrangThaiRequest huy = new HoaDonTrangThaiRequest(HoaDon.DA_HUY, "lý do", "Hệ thống");

    @Test
    void tuHuyQuaHan_tienVuaVao_hoacVuaXacNhan_hoacVuaDoiCod_thiKhongHuy() {
        kho.hd.setIdPhuongThucThanhToan(HoaDonSuaService.CHUYEN_KHOAN_ONLINE);
        LichSuThanhToan t = new LichSuThanhToan();
        t.setTrangThai(LichSuThanhToan.DA_THANH_TOAN);
        t.setSoTien(BigDecimal.valueOf(500_000));
        kho.thanhToan.add(t);
        assertFalse(kho.service.tuHuyQuaHan(1, huy), "tiền vừa vào");
        kho.thanhToan.clear();
        kho.hd.setTrangThai(HoaDon.DA_XAC_NHAN);
        assertFalse(kho.service.tuHuyQuaHan(1, huy), "đơn vừa được xác nhận");
        assertEquals(HoaDon.DA_XAC_NHAN, kho.hd.getTrangThai());
        kho.hd.setTrangThai(HoaDon.CHO_XAC_NHAN);
        kho.hd.setIdPhuongThucThanhToan(CuaHangService.COD);
        assertFalse(kho.service.tuHuyQuaHan(1, huy), "khách vừa đổi sang COD");
        kho.hd.setIdPhuongThucThanhToan(HoaDonSuaService.CHUYEN_KHOAN_ONLINE);
        assertTrue(kho.service.tuHuyQuaHan(1, huy));
        assertEquals(HoaDon.DA_HUY, kho.hd.getTrangThai());
    }

    @Test
    void khachHuyDon_nhanVienVuaXacNhan_thiKhongHuyDuoc() {
        kho.hd.setTrangThai(HoaDon.DA_XAC_NHAN);
        assertThrows(ApiException.class, () -> kho.service.khachHuyDon(1, huy));
        assertEquals(HoaDon.DA_XAC_NHAN, kho.hd.getTrangThai());
    }

    @Test
    void trungMa_thuLaiToiKhiDuoc_loiKhacThiBaoNgay() {
        AtomicInteger lan = new AtomicInteger();
        assertEquals("HD9", ThuLai.khiTrungMa(() -> {
            if (lan.incrementAndGet() == 1) throw new DataIntegrityViolationException("trùng mã");
            return "HD9";
        }));
        assertEquals(2, lan.get());
        lan.set(0);
        assertThrows(ApiException.class, () -> ThuLai.khiTrungMa(() -> {
            lan.incrementAndGet();
            throw ApiException.conflict("Hết hàng");
        }));
        assertEquals(1, lan.get(), "lỗi nghiệp vụ không thử lại");
    }

    @Test
    void datHang_khachLayTuPhien_khongLayIdTrinhDuyetGui() {
        var gui = new CuaHangService.DatHangOnlineRequest("A", "0987654321", "a@b.vn", "Số 1", "Hà Nội", "Cửa Nam", null, 3, 1, "THUHO1", List.of());
        assertNull(gui.voiKhach(null).idKhachHang());
        assertEquals(7, gui.voiKhach(7).idKhachHang());
        assertEquals("THUHO1", gui.voiKhach(7).maPhieuGiamGia());
    }
}
