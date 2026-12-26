package com.footstyle.demo.service;

import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chuyển hàng giữa các chi nhánh, hai bước: lập phiếu thì hàng rời kho gửi ngay (đang trên đường, không bán được ở đâu cả),
 * nơi nhận đếm rồi bấm nhận thì hàng mới vào kho nhận. Quản lý lập và hủy phiếu; nhân viên chỉ nhận phiếu về chi nhánh của mình.
 */
@Service
@RequiredArgsConstructor
public class ChuyenHangService {

    public static final int DA_HUY = 0;
    public static final int DANG_CHUYEN = 1;
    public static final int DA_NHAN = 2;
    static final int SO_DONG_TOI_DA = 100;

    private final JdbcTemplate jdbc;
    private final KhoChiNhanh kho;
    private final ChiNhanhService chiNhanhService;
    private final SanPhamChiTietRepository spctRepo;

    public record Dong(Integer idBienThe, Integer soLuong) {
    }

    public record LapPhieuRequest(Integer idGui, Integer idNhan, String ghiChu, List<Dong> items) {
    }

    /** items: số thực nhận từng món (bỏ trống = nhận đủ). */
    public record NhanRequest(String ghiChu, List<Dong> items) {
    }

    public record HuyRequest(String lyDo) {
    }

    /** Mới nhất trước. Nhân viên chỉ thấy phiếu có chi nhánh của mình. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> danhSach() {
        NguoiDung nd = XacThuc.nhanVien();
        Integer cuaToi = kho.cuaNhanVien(nd.id());
        Integer idToi = cuaToi == null ? kho.idChinh() : cuaToi;
        Map<Integer, List<Map<String, Object>>> dong = new HashMap<>();
        jdbc.query("SELECT d.id_phieu, d.id_san_pham_chi_tiet, d.so_luong, d.so_luong_nhan, c.ma_spct, s.ten_san_pham FROM phieu_chuyen_hang_chi_tiet d "
                + "JOIN san_pham_chi_tiet c ON c.id = d.id_san_pham_chi_tiet JOIN san_pham s ON s.id = c.id_san_pham ORDER BY c.ma_spct", r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("idBienThe", r.getInt(2));
            m.put("ma", r.getString(5));
            m.put("ten", r.getString(6));
            m.put("soLuong", r.getInt(3));
            m.put("soLuongNhan", r.getObject(4));
            dong.computeIfAbsent(r.getInt(1), k -> new ArrayList<>()).add(m);
        });
        return jdbc.query("SELECT p.*, g.ten_chi_nhanh AS ten_gui, n.ten_chi_nhanh AS ten_nhan, a.ho_ten AS nguoi_tao, b.ho_ten AS nguoi_ket_thuc "
                + "FROM phieu_chuyen_hang p JOIN chi_nhanh g ON g.id = p.id_chi_nhanh_gui JOIN chi_nhanh n ON n.id = p.id_chi_nhanh_nhan "
                + "JOIN nhan_vien a ON a.id = p.id_nguoi_tao LEFT JOIN nhan_vien b ON b.id = p.id_nguoi_ket_thuc ORDER BY p.id DESC", (r, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            int tt = r.getInt("trang_thai");
            int idGui = r.getInt("id_chi_nhanh_gui");
            int idNhan = r.getInt("id_chi_nhanh_nhan");
            m.put("id", r.getInt("id"));
            m.put("ma", r.getString("ma_phieu"));
            m.put("idGui", idGui);
            m.put("tenGui", r.getString("ten_gui"));
            m.put("idNhan", idNhan);
            m.put("tenNhan", r.getString("ten_nhan"));
            m.put("trangThai", tt);
            m.put("ghiChu", r.getString("ghi_chu"));
            m.put("nguoiTao", r.getString("nguoi_tao"));
            m.put("ngayTao", r.getTimestamp("ngay_tao").toLocalDateTime());
            m.put("nguoiKetThuc", r.getString("nguoi_ket_thuc"));
            m.put("ngayKetThuc", r.getTimestamp("ngay_ket_thuc") == null ? null : r.getTimestamp("ngay_ket_thuc").toLocalDateTime());
            m.put("ghiChuKetThuc", r.getString("ghi_chu_ket_thuc"));
            m.put("duocNhan", tt == DANG_CHUYEN && (nd.laQuanLy() || idToi.equals(idNhan)));
            m.put("duocHuy", tt == DANG_CHUYEN && nd.laQuanLy());
            m.put("items", dong.getOrDefault(r.getInt("id"), List.of()));
            return m;
        }).stream().filter(m -> nd.laQuanLy() || idToi.equals(m.get("idGui")) || idToi.equals(m.get("idNhan"))).toList();
    }

    @Transactional
    public List<Map<String, Object>> lapPhieu(LapPhieuRequest req) {
        NguoiDung nd = quanLy("lập phiếu chuyển hàng");
        if (req == null || req.idGui() == null || req.idNhan() == null) throw ApiException.badRequest("Chọn chi nhánh gửi và chi nhánh nhận.");
        if (req.idGui().equals(req.idNhan())) throw ApiException.badRequest("Chi nhánh gửi và chi nhánh nhận phải khác nhau.");
        KhoChiNhanh.ChiNhanh gui = chiNhanhService.dangMo(req.idGui());
        chiNhanhService.dangMo(req.idNhan());
        String ghiChu = ghiChu(req.ghiChu());
        if (req.items() == null || req.items().isEmpty()) throw ApiException.badRequest("Phiếu chưa có sản phẩm nào.");
        TreeMap<Integer, Integer> can = new TreeMap<>(); // xếp theo id: khóa biến thể cùng thứ tự với các chỗ bán hàng
        for (Dong d : req.items()) {
            if (d == null || d.idBienThe() == null) throw ApiException.badRequest("Dòng sản phẩm không hợp lệ.");
            if (d.soLuong() == null || d.soLuong() < 1 || d.soLuong() > 100_000) throw ApiException.badRequest("Số lượng chuyển là số nguyên từ 1.");
            can.merge(d.idBienThe(), d.soLuong(), Integer::sum);
        }
        if (can.size() > SO_DONG_TOI_DA) throw ApiException.badRequest("Một phiếu tối đa " + SO_DONG_TOI_DA + " sản phẩm.");

        Integer idGui = kho.chuan(gui.id());
        for (Map.Entry<Integer, Integer> e : can.entrySet()) {
            SanPhamChiTiet c = spctRepo.findById(e.getKey()).orElseThrow(() -> ApiException.notFound("Không tìm thấy sản phẩm cần chuyển."));
            if (!kho.tru(idGui, e.getKey(), e.getValue())) {
                throw ApiException.conflict(gui.ten() + " chỉ còn " + kho.ton(idGui, e.getKey()) + " " + c.getMaSpct() + ", không đủ chuyển " + e.getValue() + ".");
            }
        }
        String ma = MaUtil.tiepTheo("CH", jdbc.queryForList("SELECT ma_phieu FROM phieu_chuyen_hang", String.class));
        GeneratedKeyHolder khoa = new GeneratedKeyHolder();
        jdbc.update(c -> {
            PreparedStatement p = c.prepareStatement("INSERT INTO phieu_chuyen_hang (ma_phieu, id_chi_nhanh_gui, id_chi_nhanh_nhan, ghi_chu, id_nguoi_tao) "
                    + "VALUES (?, ?, ?, ?, ?)", new String[] {"id"});
            p.setString(1, ma);
            p.setInt(2, req.idGui());
            p.setInt(3, req.idNhan());
            p.setString(4, ghiChu);
            p.setInt(5, nd.id());
            return p;
        }, khoa);
        int id = khoa.getKey().intValue();
        can.forEach((idSp, sl) -> jdbc.update("INSERT INTO phieu_chuyen_hang_chi_tiet (id_phieu, id_san_pham_chi_tiet, so_luong) VALUES (?, ?, ?)", id, idSp, sl));
        return danhSach();
    }

    /** Nhận hàng. Nhận thiếu thì bắt buộc ghi lý do; phần thiếu không vào kho nào (hàng mất / hỏng dọc đường), phiếu giữ lại hai con số. */
    @Transactional
    public List<Map<String, Object>> nhan(Integer id, NhanRequest req) {
        NguoiDung nd = XacThuc.nhanVien();
        Map<String, Object> phieu = phieu(id);
        Integer idNhan = (Integer) phieu.get("id_chi_nhanh_nhan");
        if (!nd.laQuanLy() && !java.util.Objects.equals(kho.chuan(idNhan), kho.cuaNhanVien(nd.id()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ nhân viên của " + kho.ten(idNhan) + " hoặc quản lý mới nhận được phiếu này.");
        }
        TreeMap<Integer, Integer> gui = dong(id);
        TreeMap<Integer, Integer> nhan = new TreeMap<>(gui);
        if (req != null && req.items() != null) {
            for (Dong d : req.items()) {
                if (d == null || !gui.containsKey(d.idBienThe())) throw ApiException.badRequest("Có sản phẩm không nằm trong phiếu.");
                if (d.soLuong() == null || d.soLuong() < 0 || d.soLuong() > gui.get(d.idBienThe())) {
                    throw ApiException.badRequest("Số nhận phải từ 0 đến số đã gửi.");
                }
                nhan.put(d.idBienThe(), d.soLuong());
            }
        }
        String ghiChu = ghiChu(req == null ? null : req.ghiChu());
        if (!nhan.equals(gui) && ghiChu == null) throw ApiException.badRequest("Nhận thiếu so với phiếu gửi, vui lòng ghi lý do.");
        ketThuc(id, DA_NHAN, nd, ghiChu);
        nhan.forEach((idSp, sl) -> {
            jdbc.update("UPDATE phieu_chuyen_hang_chi_tiet SET so_luong_nhan = ? WHERE id_phieu = ? AND id_san_pham_chi_tiet = ?", sl, id, idSp);
            if (sl > 0) kho.cong(kho.chuan(idNhan), idSp, sl);
        });
        return danhSach();
    }

    /** Hủy phiếu đang đi: hàng trả lại kho gửi. */
    @Transactional
    public List<Map<String, Object>> huy(Integer id, HuyRequest req) {
        NguoiDung nd = quanLy("hủy phiếu chuyển hàng");
        Map<String, Object> phieu = phieu(id);
        String lyDo = ghiChu(req == null ? null : req.lyDo());
        if (lyDo == null) throw ApiException.badRequest("Vui lòng ghi lý do hủy phiếu.");
        ketThuc(id, DA_HUY, nd, lyDo);
        Integer idGui = kho.chuan((Integer) phieu.get("id_chi_nhanh_gui"));
        dong(id).forEach((idSp, sl) -> kho.cong(idGui, idSp, sl));
        return danhSach();
    }

    /** Chỉ một người kết thúc được phiếu: hai người bấm cùng lúc thì người sau nhận 0 dòng và bị từ chối. */
    private void ketThuc(Integer id, int trangThai, NguoiDung nd, String ghiChu) {
        if (jdbc.update("UPDATE phieu_chuyen_hang SET trang_thai = ?, id_nguoi_ket_thuc = ?, ngay_ket_thuc = GETDATE(), ghi_chu_ket_thuc = ? "
                + "WHERE id = ? AND trang_thai = 1", trangThai, nd.id(), ghiChu, id) == 0) {
            throw ApiException.conflict("Phiếu này đã được nhận hoặc đã hủy. Vui lòng tải lại trang.");
        }
    }

    private Map<String, Object> phieu(Integer id) {
        List<Map<String, Object>> ds = jdbc.queryForList("SELECT id_chi_nhanh_gui, id_chi_nhanh_nhan FROM phieu_chuyen_hang WHERE id = ?", id);
        if (ds.isEmpty()) throw ApiException.notFound("Không tìm thấy phiếu chuyển hàng.");
        return ds.get(0);
    }

    private TreeMap<Integer, Integer> dong(Integer id) {
        TreeMap<Integer, Integer> kq = new TreeMap<>();
        jdbc.query("SELECT id_san_pham_chi_tiet, so_luong FROM phieu_chuyen_hang_chi_tiet WHERE id_phieu = ?", r -> {
            kq.put(r.getInt(1), r.getInt(2));
        }, id);
        return kq;
    }

    private static NguoiDung quanLy(String viec) {
        NguoiDung nd = XacThuc.nhanVien();
        if (!nd.laQuanLy()) throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ quản lý được " + viec + ".");
        return nd;
    }

    private static String ghiChu(String s) {
        String g = ChiNhanhService.gon(s);
        if (g.length() > 255) throw ApiException.badRequest("Ghi chú tối đa 255 ký tự.");
        return g.isEmpty() ? null : g;
    }
}
