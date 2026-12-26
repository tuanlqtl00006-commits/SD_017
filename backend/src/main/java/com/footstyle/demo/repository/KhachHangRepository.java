package com.footstyle.demo.repository;

import com.footstyle.demo.entity.KhachHang;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface KhachHangRepository extends JpaRepository<KhachHang, Integer> {

    List<KhachHang> findByTrangThaiOrderByHoTenAsc(Integer trangThai);

    boolean existsByEmail(String email);

    boolean existsBySdt(String sdt);

    /** Kiểm tra trùng khi THÊM (idBoQua = -1) hoặc SỬA (idBoQua = id khách đang sửa, không tính chính khách này). */
    boolean existsByEmailIgnoreCaseAndIdNot(String email, Integer idBoQua);

    boolean existsBySdtAndIdNot(String sdt, Integer idBoQua);

    boolean existsByMaKhachHang(String maKhachHang);

    /** Đăng nhập của khách hàng (trang bán online): theo email hoặc SĐT. */
    java.util.Optional<KhachHang> findFirstByEmailIgnoreCase(String email);

    java.util.Optional<KhachHang> findFirstBySdt(String sdt);

    /** Đọc khách và KHÓA dòng tới hết giao dịch (đổi điểm: bấm nhiều lần cùng lúc không tiêu quá số điểm đang có). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT k FROM KhachHang k WHERE k.id = :id")
    java.util.Optional<KhachHang> khoaTheoId(@Param("id") Integer id);

    @Query("SELECT k FROM KhachHang k WHERE k.hoTen LIKE %:keyword% OR k.sdt LIKE %:keyword% "
            + "OR k.email LIKE %:keyword% OR k.maKhachHang LIKE %:keyword% ORDER BY k.id DESC")
    List<KhachHang> searchKhachHang(@Param("keyword") String keyword);
}
