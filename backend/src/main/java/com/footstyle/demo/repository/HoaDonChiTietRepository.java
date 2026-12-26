package com.footstyle.demo.repository;

import com.footstyle.demo.entity.HoaDonChiTiet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface HoaDonChiTietRepository extends JpaRepository<HoaDonChiTiet, Integer> {
    List<HoaDonChiTiet> findByHoaDon_IdOrderByIdAsc(Integer idHoaDon);

    /** Chi tiết của các hóa đơn có trạng thái `trangThai`, tạo trong khoảng [tu, den] (thống kê sản phẩm bán chạy). */
    List<HoaDonChiTiet> findByHoaDon_TrangThaiAndHoaDon_NgayTaoBetween(Integer trangThai, java.time.LocalDateTime tu, java.time.LocalDateTime den);

    /** Chi tiết của nhiều hóa đơn (danh sách "Đơn hàng của tôi", lấy một lần thay vì hỏi từng đơn). */
    List<HoaDonChiTiet> findByHoaDon_IdInOrderByIdAsc(java.util.Collection<Integer> idHoaDon);

    /**
     * Sức bán của từng biến thể: { idSanPhamChiTiet, số lượng bán từ lúc tu, lần bán gần nhất } của các hóa đơn có trạng thái trong trangThai
     * (gợi ý nhập hàng). Lần bán gần nhất tính trên mọi thời gian.
     */
    @org.springframework.data.jpa.repository.Query("SELECT c.sanPhamChiTiet.id, SUM(CASE WHEN c.hoaDon.ngayTao >= :tu THEN c.soLuong ELSE 0 END), MAX(c.hoaDon.ngayTao) "
            + "FROM HoaDonChiTiet c WHERE c.hoaDon.trangThai IN :trangThai GROUP BY c.sanPhamChiTiet.id")
    List<Object[]> sucBanTheoBienThe(@org.springframework.data.repository.query.Param("trangThai") java.util.Collection<Integer> trangThai,
                                     @org.springframework.data.repository.query.Param("tu") java.time.LocalDateTime tu);
}
