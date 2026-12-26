package com.footstyle.demo.service;

import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.function.ToIntFunction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tồn kho theo chi nhánh, và đơn / nhân viên / ca thuộc chi nhánh nào.
 *
 * <p>san_pham_chi_tiet.so_luong_ton vẫn là TỔNG hàng của cả cửa hàng. Bảng ton_kho_chi_nhanh chỉ giữ phần nằm ở các chi nhánh khác,
 * nên hàng ở chi nhánh chính = tổng - phần đó. Nhờ vậy nhập hàng, sửa tồn, nhập Excel như trước giờ đều là nhập vào chi nhánh chính.
 *
 * <p>Id chi nhánh trong lớp này: null = chi nhánh chính. Không có dòng ở bảng nối cũng là chi nhánh chính.
 *
 * <p>Mọi lần trừ / cộng đều khóa dòng biến thể (câu UPDATE tổng) TRƯỚC rồi mới đụng dòng chi nhánh, để không chờ vòng nhau.
 */
@Component
public class KhoChiNhanh {

    private final SanPhamChiTietRepository spctRepo;
    /** null = test dựng tay, không có CSDL: coi như chỉ có một chi nhánh. */
    private final JdbcTemplate jdbc;

    public record ChiNhanh(Integer id, String ten, boolean chinh) {
    }

    @Autowired
    public KhoChiNhanh(SanPhamChiTietRepository spctRepo, JdbcTemplate jdbc) {
        this.spctRepo = spctRepo;
        this.jdbc = jdbc;
    }

    static KhoChiNhanh motChiNhanh(SanPhamChiTietRepository spctRepo) {
        return new KhoChiNhanh(spctRepo, null);
    }

    /* ===================== Chi nhánh ===================== */

    /** Đã mở thêm chi nhánh ngoài chi nhánh chính chưa. */
    public boolean nhieu() {
        return jdbc != null && so("SELECT COUNT(*) FROM chi_nhanh WHERE la_chinh = 0") > 0;
    }

    /** Các chi nhánh đang hoạt động, chi nhánh chính đứng đầu. */
    public List<ChiNhanh> dangHoatDong() {
        if (jdbc == null) return List.of();
        return jdbc.query("SELECT id, ten_chi_nhanh, la_chinh FROM chi_nhanh WHERE trang_thai = 1 ORDER BY la_chinh DESC, id",
                (r, i) -> new ChiNhanh(r.getInt(1), r.getString(2), r.getBoolean(3)));
    }

    public Integer idChinh() {
        return jdbc == null ? null : mot("SELECT id FROM chi_nhanh WHERE la_chinh = 1");
    }

    /** Id thật -> id dùng trong lớp này (chi nhánh chính thành null). */
    public Integer chuan(Integer id) {
        return id == null || id.equals(idChinh()) ? null : id;
    }

    public String ten(Integer idCn) {
        if (jdbc == null) return "";
        List<String> t = idCn == null ? jdbc.queryForList("SELECT ten_chi_nhanh FROM chi_nhanh WHERE la_chinh = 1", String.class)
                : jdbc.queryForList("SELECT ten_chi_nhanh FROM chi_nhanh WHERE id = ?", String.class, idCn);
        return t.isEmpty() ? "" : t.get(0);
    }

    /** " ở <tên chi nhánh>" để ghép vào câu báo thiếu hàng; chỉ có một chi nhánh thì để trống. */
    String oDau(Integer idCn) {
        return nhieu() ? " ở " + ten(idCn) : "";
    }

    public Integer cuaNhanVien(Integer idNv) {
        return thuoc("SELECT id_chi_nhanh FROM nhan_vien_chi_nhanh WHERE id_nhan_vien = ?", idNv);
    }

    public Integer cuaHoaDon(Integer idHd) {
        return thuoc("SELECT id_chi_nhanh FROM hoa_don_chi_nhanh WHERE id_hoa_don = ?", idHd);
    }

    public Integer cuaCa(Integer idCa) {
        return thuoc("SELECT id_chi_nhanh FROM giao_ca_chi_nhanh WHERE id_giao_ca = ?", idCa);
    }

    boolean cungChiNhanh(Integer idNv1, Integer idNv2) {
        return Objects.equals(cuaNhanVien(idNv1), cuaNhanVien(idNv2));
    }

    /** Nhân viên không ở chi nhánh chính: { id nhân viên: id chi nhánh }. */
    Map<Integer, Integer> nhanVienTheoChiNhanh() {
        return bangNoi("SELECT id_nhan_vien, id_chi_nhanh FROM nhan_vien_chi_nhanh");
    }

    /** Đơn không thuộc chi nhánh chính: { id đơn: id chi nhánh }. */
    Map<Integer, Integer> hoaDonTheoChiNhanh() {
        return bangNoi("SELECT id_hoa_don, id_chi_nhanh FROM hoa_don_chi_nhanh");
    }

    /** Như trên nhưng chỉ của các đơn này (một trang danh sách). */
    Map<Integer, Integer> hoaDonTheoChiNhanh(Collection<Integer> idHd) {
        if (jdbc == null || idHd.isEmpty()) return Map.of();
        Map<Integer, Integer> tatCa = hoaDonTheoChiNhanh();
        tatCa.keySet().retainAll(idHd);
        return tatCa;
    }

    Map<Integer, Integer> caTheoChiNhanh() {
        return bangNoi("SELECT id_giao_ca, id_chi_nhanh FROM giao_ca_chi_nhanh");
    }

    /** Quản lý / nhân viên đã chọn chi nhánh giao cho đơn chưa (chọn chi nhánh chính cũng có dòng). */
    boolean daChonChiNhanh(Integer idHd) {
        return jdbc != null && so("SELECT COUNT(*) FROM hoa_don_chi_nhanh WHERE id_hoa_don = ?", idHd) > 0;
    }

    /** idThatCn: id thật của chi nhánh; null = bỏ chọn, để hệ thống tự chọn lúc xác nhận. */
    void chonChoDon(Integer idHd, Integer idThatCn) {
        jdbc.update("DELETE FROM hoa_don_chi_nhanh WHERE id_hoa_don = ?", idHd);
        if (idThatCn != null) ganHoaDon(idHd, idThatCn);
    }

    /** Tên mọi chi nhánh (kể cả đã ngừng) theo id thật. */
    Map<Integer, String> tatCaTen() {
        Map<Integer, String> kq = new HashMap<>();
        if (jdbc != null) jdbc.query("SELECT id, ten_chi_nhanh FROM chi_nhanh", r -> {
            kq.put(r.getInt(1), r.getString(2));
        });
        return kq;
    }

    void ganHoaDon(Integer idHd, Integer idCn) {
        if (jdbc == null || idCn == null) return;
        jdbc.update("INSERT INTO hoa_don_chi_nhanh (id_hoa_don, id_chi_nhanh) VALUES (?, ?)", idHd, idCn);
    }

    void ganCa(Integer idCa, Integer idCn) {
        if (jdbc == null || idCn == null) return;
        jdbc.update("INSERT INTO giao_ca_chi_nhanh (id_giao_ca, id_chi_nhanh) VALUES (?, ?)", idCa, idCn);
    }

    /** Ca đã giao gần nhất của chi nhánh (mỗi chi nhánh một két tiền). -1 trong câu SQL = ca không có dòng nối, tức chi nhánh chính. */
    Integer caGiaoGanNhat(Integer idCn) {
        return mot("SELECT TOP 1 g.id FROM giao_ca g LEFT JOIN giao_ca_chi_nhanh m ON m.id_giao_ca = g.id "
                + "WHERE g.trang_thai = 2 AND ISNULL(m.id_chi_nhanh, -1) = ? ORDER BY g.thoi_gian_ket_ca DESC, g.id DESC", idCn == null ? -1 : idCn);
    }

    boolean coCaNhanTu(Integer idCn, LocalDateTime luc) {
        return so("SELECT COUNT(*) FROM giao_ca g LEFT JOIN giao_ca_chi_nhanh m ON m.id_giao_ca = g.id "
                + "WHERE g.thoi_gian_nhan_ca >= ? AND ISNULL(m.id_chi_nhanh, -1) = ?", Timestamp.valueOf(luc), idCn == null ? -1 : idCn) > 0;
    }

    /* ===================== Tồn kho ===================== */

    /** Trừ hàng của chi nhánh. false = chi nhánh đó không đủ (dù cả cửa hàng còn), không trừ gì. */
    public boolean tru(Integer idCn, Integer idSpct, int soLuong) {
        if (spctRepo.truTonKho(idSpct, soLuong) == 0) return false;
        if (jdbc == null) return true;
        // Dòng biến thể đã khóa ở câu trên nên phần ở chi nhánh khác không đổi trong lúc kiểm tra
        boolean du = idCn == null
                ? tong(idSpct) >= oChiNhanhKhac(idSpct)
                : jdbc.update("UPDATE ton_kho_chi_nhanh SET so_luong = so_luong - ? WHERE id_chi_nhanh = ? AND id_san_pham_chi_tiet = ? AND so_luong >= ?",
                        soLuong, idCn, idSpct, soLuong) > 0;
        if (!du) spctRepo.congTonKho(idSpct, soLuong);
        return du;
    }

    public void cong(Integer idCn, Integer idSpct, int soLuong) {
        spctRepo.congTonKho(idSpct, soLuong);
        if (jdbc == null || idCn == null) return;
        if (jdbc.update("UPDATE ton_kho_chi_nhanh SET so_luong = so_luong + ? WHERE id_chi_nhanh = ? AND id_san_pham_chi_tiet = ?", soLuong, idCn, idSpct) == 0) {
            jdbc.update("INSERT INTO ton_kho_chi_nhanh (id_chi_nhanh, id_san_pham_chi_tiet, so_luong) VALUES (?, ?, ?)", idCn, idSpct, soLuong);
        }
    }

    /** Số còn của một biến thể ở chi nhánh, đọc thẳng từ CSDL. */
    public int ton(Integer idCn, Integer idSpct) {
        if (jdbc == null) return spctRepo.findById(idSpct).map(KhoChiNhanh::tongCua).orElse(0);
        if (idCn == null) return Math.max(0, tong(idSpct) - oChiNhanhKhac(idSpct));
        return so("SELECT ISNULL(SUM(so_luong), 0) FROM ton_kho_chi_nhanh WHERE id_chi_nhanh = ? AND id_san_pham_chi_tiet = ?", idCn, idSpct);
    }

    /** Hàm tính số còn ở chi nhánh cho cả danh sách biến thể (chỉ một câu truy vấn). */
    ToIntFunction<SanPhamChiTiet> tonTheo(Integer idCn) {
        if (jdbc == null) return KhoChiNhanh::tongCua;
        if (idCn == null) {
            Map<Integer, Integer> khac = bang("SELECT id_san_pham_chi_tiet, SUM(so_luong) FROM ton_kho_chi_nhanh GROUP BY id_san_pham_chi_tiet");
            return c -> Math.max(0, tongCua(c) - khac.getOrDefault(c.getId(), 0));
        }
        Map<Integer, Integer> oDay = tonCua(idCn);
        return c -> oDay.getOrDefault(c.getId(), 0);
    }

    /** Biến thể chi nhánh (không phải chi nhánh chính) đang có hoặc từng có: { id biến thể: số còn }. */
    Map<Integer, Integer> tonCua(Integer idCn) {
        return bang("SELECT id_san_pham_chi_tiet, so_luong FROM ton_kho_chi_nhanh WHERE id_chi_nhanh = " + idCn.intValue());
    }

    /** Số hàng của biến thể đang nằm ở các chi nhánh ngoài chi nhánh chính. */
    public int oChiNhanhKhac(Integer idSpct) {
        return jdbc == null ? 0 : so("SELECT ISNULL(SUM(so_luong), 0) FROM ton_kho_chi_nhanh WHERE id_san_pham_chi_tiet = ?", idSpct);
    }

    /**
     * Trừ kho cho cả đơn online từ MỘT chi nhánh: chi nhánh đã chọn cho đơn; chưa chọn thì chi nhánh chính nếu đủ, không thì chi nhánh
     * đầu tiên đủ cả đơn. false = không chi nhánh nào đủ, không trừ gì.
     */
    boolean truCaDon(Integer idHd, SortedMap<Integer, Integer> canTru) {
        boolean chuaChon = nhieu() && !daChonChiNhanh(idHd);
        Integer idCn = chuaChon ? null : cuaHoaDon(idHd);
        if (chuaChon) {
            for (ChiNhanh cn : dangHoatDong()) {
                Integer id = cn.chinh() ? null : cn.id();
                if (duCaDon(id, canTru)) {
                    idCn = id;
                    break;
                }
            }
        }
        List<Map.Entry<Integer, Integer>> daTru = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : canTru.entrySet()) {
            if (!tru(idCn, e.getKey(), e.getValue())) {
                for (Map.Entry<Integer, Integer> d : daTru) cong(idCn, d.getKey(), d.getValue());
                return false;
            }
            daTru.add(e);
        }
        if (chuaChon) ganHoaDon(idHd, idCn);
        return true;
    }

    boolean duCaDon(Integer idCn, Map<Integer, Integer> can) {
        return can.entrySet().stream().allMatch(e -> ton(idCn, e.getKey()) >= e.getValue());
    }

    /** Vì sao không trừ được dù cả cửa hàng đủ hàng: mỗi món đang nằm ở đâu. */
    String moTaPhanTan(Map<Integer, Integer> can) {
        List<String> mon = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : can.entrySet()) {
            List<String> noi = dangHoatDong().stream().map(cn -> cn.ten() + " còn " + ton(cn.chinh() ? null : cn.id(), e.getKey())).toList();
            mon.add(spctRepo.findById(e.getKey()).map(SanPhamChiTiet::getMaSpct).orElse("?") + " cần " + e.getValue() + " (" + String.join(", ", noi) + ")");
        }
        return String.join("; ", mon);
    }

    /* ===================== Hàm phụ ===================== */

    private static int tongCua(SanPhamChiTiet c) {
        return c.getSoLuongTon() == null ? 0 : c.getSoLuongTon();
    }

    private int tong(Integer idSpct) {
        return so("SELECT ISNULL(MAX(so_luong_ton), 0) FROM san_pham_chi_tiet WHERE id = ?", idSpct);
    }

    private Integer thuoc(String sql, Integer id) {
        return jdbc == null || id == null ? null : chuan(mot(sql, id));
    }

    private Integer mot(String sql, Object... thamSo) {
        List<Integer> ds = jdbc.queryForList(sql, Integer.class, thamSo);
        return ds.isEmpty() ? null : ds.get(0);
    }

    private int so(String sql, Object... thamSo) {
        Integer n = jdbc.queryForObject(sql, Integer.class, thamSo);
        return n == null ? 0 : n;
    }

    /** Bảng nối -> map, bỏ dòng trỏ tới chi nhánh chính (đơn được chọn tay): "không có trong map" nghĩa là chi nhánh chính. */
    private Map<Integer, Integer> bangNoi(String sql) {
        Map<Integer, Integer> kq = bang(sql);
        Integer chinh = idChinh();
        kq.values().removeIf(v -> v.equals(chinh));
        return kq;
    }

    private Map<Integer, Integer> bang(String sql) {
        Map<Integer, Integer> kq = new HashMap<>();
        if (jdbc == null) return kq;
        jdbc.query(sql, r -> {
            kq.put(r.getInt(1), r.getInt(2));
        });
        return kq;
    }
}
