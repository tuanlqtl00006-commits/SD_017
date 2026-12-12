package com.footstyle.demo.repository;

import com.footstyle.demo.entity.LichSuThanhToan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface LichSuThanhToanRepository extends JpaRepository<LichSuThanhToan, Integer> {
    List<LichSuThanhToan> findByHoaDon_IdOrderByThoiGianAscIdAsc(Integer idHoaDon);

    /** Các lần trả tiền của mọi hóa đơn thuộc một ca (tổng kết giao ca: tách tiền mặt / chuyển khoản). */
    List<LichSuThanhToan> findByHoaDon_IdGiaoCa(Integer idGiaoCa);

    /** Các lần thanh toán của hóa đơn có trạng thái `trangThai`, tạo trong khoảng [tu, den] (thống kê theo phương thức). */
    List<LichSuThanhToan> findByHoaDon_TrangThaiAndHoaDon_NgayTaoBetween(Integer trangThai, java.time.LocalDateTime tu, java.time.LocalDateTime den);

    /**
     * Theo từng hóa đơn trong danh sách, các dòng thanh toán có trạng thái `trangThai`: mỗi dòng [idHoaDon, tổng tiền khách trả (số dương),
     * tổng tiền đã hoàn (dòng âm, lấy trị tuyệt đối)]. Dùng cho cột "Thanh toán" ở danh sách hóa đơn.
     */
    @org.springframework.data.jpa.repository.Query("select t.hoaDon.id, sum(case when t.soTien > 0 then t.soTien else 0 end), "
            + "sum(case when t.soTien < 0 then -t.soTien else 0 end) from LichSuThanhToan t "
            + "where t.hoaDon.id in :ids and t.trangThai = :trangThai group by t.hoaDon.id")
    List<Object[]> tongDaTraTheoHoaDon(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Integer> ids,
                                      @org.springframework.data.repository.query.Param("trangThai") Integer trangThai);
}
