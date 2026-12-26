package com.footstyle.demo.repository;

import com.footstyle.demo.entity.PhieuGiamGia;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhieuGiamGiaRepository extends JpaRepository<PhieuGiamGia, Integer> {

    List<PhieuGiamGia> findAllByOrderByIdDesc();

    boolean existsByMaPhieuIgnoreCase(String maPhieu);

    /** Các phiếu có mã bắt đầu bằng dau (hạng thành viên: tìm phiếu ưu đãi đã tặng). */
    List<PhieuGiamGia> findByMaPhieuStartingWith(String dau);

    java.util.Optional<PhieuGiamGia> findFirstByMaPhieuIgnoreCase(String maPhieu);

    /**
     * Đọc phiếu và KHÓA dòng tới hết giao dịch, gọi TRƯỚC khi kiểm tra điều kiện rồi dùng phiếu: một khách thanh toán hai đơn cùng lúc
     * không dùng được phiếu cá nhân hai lần / vượt giới hạn mỗi khách; sửa phiếu không ghi đè số lượt vừa bán.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from PhieuGiamGia p where p.id = :id")
    java.util.Optional<PhieuGiamGia> khoaTheoId(@org.springframework.data.repository.query.Param("id") Integer id);

    @org.springframework.data.jpa.repository.Query("select p.id from PhieuGiamGia p where upper(p.maPhieu) = upper(:ma)")
    java.util.Optional<Integer> idTheoMa(@org.springframework.data.repository.query.Param("ma") String ma);

    default java.util.Optional<PhieuGiamGia> khoaTheoMa(String ma) {
        return idTheoMa(ma).flatMap(this::khoaTheoId);
    }

    /**
     * Bán hàng: tăng lượt đã dùng CÓ ĐIỀU KIỆN (chỉ khi phiếu còn lượt). Trả về 0 nếu phiếu vừa hết lượt (2 máy cùng dùng lượt cuối).
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update PhieuGiamGia p set p.soLuongDaDung = coalesce(p.soLuongDaDung, 0) + 1 "
            + "where p.id = :id and (p.soLuong is null or coalesce(p.soLuongDaDung, 0) < p.soLuong)")
    int tangLuotDung(@org.springframework.data.repository.query.Param("id") Integer id);

    /**
     * Hủy hóa đơn đã dùng phiếu: trả lại một lượt, CÓ ĐIỀU KIỆN lượt đã dùng còn lớn hơn 0 (không bao giờ âm). Trả về 0 nếu không giảm được.
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update PhieuGiamGia p set p.soLuongDaDung = p.soLuongDaDung - 1 "
            + "where p.id = :id and p.soLuongDaDung > 0")
    int giamLuotDung(@org.springframework.data.repository.query.Param("id") Integer id);
}
