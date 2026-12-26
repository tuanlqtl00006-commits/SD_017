package com.footstyle.demo.repository;

import com.footstyle.demo.entity.HoaDon;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface HoaDonRepository extends JpaRepository<HoaDon, Integer>, JpaSpecificationExecutor<HoaDon> {
    Optional<HoaDon> findFirstByMaHoaDonIgnoreCase(String maHoaDon);

    /**
     * Đọc hóa đơn và KHÓA dòng tới hết giao dịch. Mọi thao tác ghi (đổi trạng thái, thanh toán, sửa đơn, hủy...) phải đọc bằng hàm này:
     * hai người bấm cùng lúc thì người sau chờ, rồi thấy trạng thái mới và bị từ chối, không trừ kho / ghi thu tiền hai lần.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HoaDon h where h.id = :id")
    Optional<HoaDon> khoaTheoId(@Param("id") Integer id);

    @Query("select h.id from HoaDon h where upper(h.maHoaDon) = upper(:ma)")
    Optional<Integer> idTheoMa(@Param("ma") String ma);

    /** Như khoaTheoId nhưng tìm theo mã: lấy id trước rồi mới khóa đúng một dòng (khóa khi dò mã sẽ khóa lan cả bảng). */
    default Optional<HoaDon> khoaTheoMa(String ma) {
        return idTheoMa(ma).flatMap(this::khoaTheoId);
    }

    /** Đơn có SĐT người nhận hoặc SĐT khách hàng đúng `sdt`, mới nhất trước (tra cứu đơn theo số điện thoại; dùng Pageable để giới hạn số đơn). */
    @Query("select h from HoaDon h left join h.khachHang k where h.sdtNguoiNhan = :sdt or k.sdt = :sdt order by h.id desc")
    List<HoaDon> timTheoSdt(@Param("sdt") String sdt, Pageable pageable);

    Page<HoaDon> findByTrangThai(Integer trangThai, Pageable pageable);

    /** Số đơn (chưa hủy) của một khách đã dùng một phiếu: kiểm tra giới hạn số lần dùng mỗi khách. */
    long countByKhachHang_IdAndPhieuGiamGia_IdAndTrangThaiNot(Integer idKhachHang, Integer idPhieuGiamGia, Integer trangThai);

    /** Hóa đơn bán trong một ca (giai đoạn 3: hoa_don.id_giao_ca). */
    List<HoaDon> findByIdGiaoCaOrderByNgayTaoAsc(Integer idGiaoCa);

    /** Mọi hóa đơn tạo trong khoảng [tu, den] (thống kê so sánh: doanh thu dự kiến tính cả đơn chưa hoàn thành). */
    List<HoaDon> findByNgayTaoBetween(java.time.LocalDateTime tu, java.time.LocalDateTime den);

    /** Hóa đơn chờ tại quầy của một nhân viên (loại 1, trạng thái 1 - chưa thanh toán), cũ trước. */
    List<HoaDon> findByNhanVien_IdAndLoaiDonAndTrangThaiOrderByNgayTaoAscIdAsc(Integer idNhanVien, Integer loaiDon, Integer trangThai);

    /** Mọi mã hóa đơn (để cấp mã mới = số lớn nhất + 1). */
    @Query("select h.maHoaDon from HoaDon h")
    List<String> findAllMaHoaDon();

    /**
     * Mỗi khách đã mua: { idKhachHang, số đơn có trạng thái trangThai, ngày tạo đơn gần nhất }.
     * Dùng cho bảng chọn khách khi tặng phiếu cá nhân (cột "Tổng đơn", "Mua gần nhất"); truyền HoaDon.HOAN_THANH.
     */
    @Query("SELECT h.khachHang.id, COUNT(h), MAX(h.ngayTao) FROM HoaDon h "
            + "WHERE h.khachHang IS NOT NULL AND h.trangThai = :trangThai GROUP BY h.khachHang.id")
    List<Object[]> thongKeMuaHangTheoKhach(@Param("trangThai") Integer trangThai);

    /**
     * Đơn theo phiếu giảm giá: { id phiếu (null = đơn không dùng phiếu), số đơn, tổng tiền giảm, tổng thành tiền, tổng phí vận chuyển, số khách }.
     */
    @Query("SELECT p.id, COUNT(h), SUM(h.soTienGiam), SUM(h.thanhTien), SUM(h.phiVanChuyen), COUNT(DISTINCT k.id) FROM HoaDon h "
            + "LEFT JOIN h.phieuGiamGia p LEFT JOIN h.khachHang k WHERE h.trangThai = :trangThai AND h.ngayTao >= :tu GROUP BY p.id")
    List<Object[]> donTheoPhieu(@Param("trangThai") Integer trangThai, @Param("tu") java.time.LocalDateTime tu);

    /** Id các khách có đơn ở một trong các trạng thái này, tạo từ lúc tu (biết khách nào gần đây vẫn mua). */
    @Query("SELECT DISTINCT h.khachHang.id FROM HoaDon h WHERE h.khachHang IS NOT NULL AND h.trangThai IN :trangThai AND h.ngayTao >= :tu")
    List<Integer> khachCoDonTu(@Param("trangThai") java.util.Collection<Integer> trangThai, @Param("tu") java.time.LocalDateTime tu);

    /**
     * Chi tiêu của từng khách: { idKhachHang, số đơn, tổng thành tiền, tổng phí vận chuyển } của các đơn có trạng thái trangThai.
     * Dùng để xét hạng thành viên (chi tiêu = thành tiền - phí vận chuyển); truyền HoaDon.HOAN_THANH.
     */
    @Query("SELECT h.khachHang.id, COUNT(h), SUM(h.thanhTien), SUM(h.phiVanChuyen) FROM HoaDon h "
            + "WHERE h.khachHang IS NOT NULL AND h.trangThai = :trangThai GROUP BY h.khachHang.id")
    List<Object[]> chiTieuTheoKhach(@Param("trangThai") Integer trangThai);

    /** Như {@link #chiTieuTheoKhach} nhưng chỉ tính đơn tạo từ lúc tu (xét hạng theo 12 tháng gần nhất). */
    @Query("SELECT h.khachHang.id, COUNT(h), SUM(h.thanhTien), SUM(h.phiVanChuyen) FROM HoaDon h "
            + "WHERE h.khachHang IS NOT NULL AND h.trangThai = :trangThai AND h.ngayTao >= :tu GROUP BY h.khachHang.id")
    List<Object[]> chiTieuTheoKhachTu(@Param("trangThai") Integer trangThai, @Param("tu") java.time.LocalDateTime tu);

    /** Đơn của một khách, mới nhất trước ("Đơn hàng của tôi"). */
    List<HoaDon> findByKhachHang_IdOrderByNgayTaoDescIdDesc(Integer idKhachHang, Pageable pageable);

    /** Tên phương thức thanh toán theo id. */
    @Query(value = "SELECT ten_phuong_thuc FROM phuong_thuc_thanh_toan WHERE id = :id", nativeQuery = true)
    String findTenPhuongThucThanhToan(@Param("id") Integer id);

    /** Hóa đơn có trạng thái `trangThai`, tạo trong khoảng [tu, den] (thống kê). */
    List<HoaDon> findByTrangThaiAndNgayTaoBetween(Integer trangThai, java.time.LocalDateTime tu, java.time.LocalDateTime den);
}
