package com.footstyle.demo.service;

import com.footstyle.demo.entity.NhanVien;
import com.footstyle.demo.entity.SanPhamChiTiet;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.exception.LoiForm;
import com.footstyle.demo.repository.NhanVienRepository;
import com.footstyle.demo.repository.SanPhamChiTietRepository;
import com.footstyle.demo.security.NguoiDung;
import com.footstyle.demo.security.XacThuc;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quản lý chi nhánh: thêm / sửa / ngừng, xếp nhân viên về chi nhánh, xem tồn kho từng nơi, chọn chi nhánh giao đơn online. */
@Service
@RequiredArgsConstructor
public class ChiNhanhService {

    private final JdbcTemplate jdbc;
    private final KhoChiNhanh kho;
    private final NhanVienRepository nhanVienRepo;
    private final SanPhamChiTietRepository spctRepo;

    /** Địa chỉ cửa hàng đang ghi trên web: hiện cho chi nhánh chính khi quản lý chưa nhập riêng. */
    @Value("${app.cua-hang.dia-chi:}")
    private String diaChiCuaHang;

    public record ChiNhanhRequest(String ten, String diaChi, String sdt) {
    }

    /* ===================== Danh sách, thêm, sửa ===================== */

    @Transactional(readOnly = true)
    public List<Map<String, Object>> danhSach() {
        List<Map<String, Object>> ds = jdbc.query("SELECT c.id, c.ma_chi_nhanh, c.ten_chi_nhanh, c.dia_chi, c.sdt, c.la_chinh, c.trang_thai, "
                + "(SELECT COUNT(*) FROM nhan_vien n LEFT JOIN nhan_vien_chi_nhanh m ON m.id_nhan_vien = n.id WHERE n.trang_thai = 1 "
                + "AND (m.id_chi_nhanh = c.id OR (m.id_chi_nhanh IS NULL AND c.la_chinh = 1))) AS so_nhan_vien, "
                + "CASE WHEN c.la_chinh = 1 THEN (SELECT ISNULL(SUM(so_luong_ton), 0) FROM san_pham_chi_tiet) - (SELECT ISNULL(SUM(so_luong), 0) FROM ton_kho_chi_nhanh) "
                + "ELSE (SELECT ISNULL(SUM(so_luong), 0) FROM ton_kho_chi_nhanh t WHERE t.id_chi_nhanh = c.id) END AS ton_kho "
                + "FROM chi_nhanh c ORDER BY c.la_chinh DESC, c.id", (r, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            boolean chinh = r.getBoolean("la_chinh");
            String diaChi = r.getString("dia_chi");
            m.put("id", r.getInt("id"));
            m.put("ma", r.getString("ma_chi_nhanh"));
            m.put("ten", r.getString("ten_chi_nhanh"));
            m.put("diaChi", diaChi == null && chinh && !diaChiCuaHang.isBlank() ? diaChiCuaHang : diaChi);
            m.put("sdt", r.getString("sdt"));
            m.put("chinh", chinh);
            m.put("hoatDong", r.getInt("trang_thai") == 1);
            m.put("soNhanVien", r.getInt("so_nhan_vien"));
            m.put("tonKho", r.getLong("ton_kho"));
            return m;
        });
        return ds;
    }

    /** Chi nhánh của người đang đăng nhập; nhieu = false thì màn hình không cần nhắc tới chi nhánh. */
    @Transactional(readOnly = true)
    public Map<String, Object> cuaToi() {
        NguoiDung nd = XacThuc.nhanVien();
        Integer id = kho.cuaNhanVien(nd.id());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nhieu", kho.nhieu());
        m.put("id", id == null ? kho.idChinh() : id);
        m.put("ten", kho.ten(id));
        m.put("ds", kho.dangHoatDong().stream().map(c -> Map.of("id", c.id(), "ten", c.ten())).toList());
        return m;
    }

    @Transactional
    public List<Map<String, Object>> them(ChiNhanhRequest req) {
        String[] v = kiemTra(req, -1);
        String ma = MaUtil.tiepTheo("CN", jdbc.queryForList("SELECT ma_chi_nhanh FROM chi_nhanh", String.class));
        jdbc.update("INSERT INTO chi_nhanh (ma_chi_nhanh, ten_chi_nhanh, dia_chi, sdt) VALUES (?, ?, ?, ?)", ma, v[0], v[1], v[2]);
        return danhSach();
    }

    @Transactional
    public List<Map<String, Object>> sua(Integer id, ChiNhanhRequest req) {
        String[] v = kiemTra(req, id);
        if (jdbc.update("UPDATE chi_nhanh SET ten_chi_nhanh = ?, dia_chi = ?, sdt = ?, ngay_cap_nhat = GETDATE() WHERE id = ?", v[0], v[1], v[2], id) == 0) {
            throw ApiException.notFound("Không tìm thấy chi nhánh.");
        }
        return danhSach();
    }

    private String[] kiemTra(ChiNhanhRequest req, Integer idBoQua) {
        LoiForm loi = new LoiForm();
        String ten = gon(req == null ? null : req.ten());
        String diaChi = gon(req == null ? null : req.diaChi());
        String sdt = req == null || req.sdt() == null ? "" : req.sdt().replaceAll("[\\s.-]", "");
        if (ten.isEmpty()) loi.them("ten", "Vui lòng nhập tên chi nhánh.");
        else if (ten.length() > 100) loi.them("ten", "Tên chi nhánh tối đa 100 ký tự.");
        else if (so("SELECT COUNT(*) FROM chi_nhanh WHERE ten_chi_nhanh = ? AND id <> ?", ten, idBoQua) > 0) loi.trung("ten", "Tên chi nhánh đã có.");
        if (diaChi.isEmpty()) loi.them("diaChi", "Vui lòng nhập địa chỉ.");
        else if (diaChi.length() > 255) loi.them("diaChi", "Địa chỉ tối đa 255 ký tự.");
        if (!sdt.isEmpty() && !QuyTacDuLieu.SDT.matcher(sdt).matches()) loi.them("sdt", QuyTacDuLieu.LOI_SDT);
        loi.nemNeuCoLoi();
        return new String[] {ten, diaChi, sdt.isEmpty() ? null : sdt};
    }

    /** Ngừng / mở lại. Chỉ ngừng được khi chi nhánh đã trống: không còn hàng, nhân viên, đơn đang làm, phiếu chuyển đang đi. */
    @Transactional
    public List<Map<String, Object>> doiTrangThai(Integer id) {
        Map<String, Object> cn = danhSach().stream().filter(m -> m.get("id").equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy chi nhánh."));
        boolean dangMo = Boolean.TRUE.equals(cn.get("hoatDong"));
        if (dangMo) {
            if (Boolean.TRUE.equals(cn.get("chinh"))) throw ApiException.conflict("Không ngừng được chi nhánh chính.");
            List<String> con = new ArrayList<>();
            if ((Long) cn.get("tonKho") > 0) con.add(cn.get("tonKho") + " sản phẩm trong kho");
            if ((Integer) cn.get("soNhanVien") > 0) con.add(cn.get("soNhanVien") + " nhân viên");
            int don = so("SELECT COUNT(*) FROM hoa_don h JOIN hoa_don_chi_nhanh m ON m.id_hoa_don = h.id WHERE m.id_chi_nhanh = ? AND h.trang_thai NOT IN (0, 6, 7)", id);
            if (don > 0) con.add(don + " đơn chưa xong");
            int phieu = so("SELECT COUNT(*) FROM phieu_chuyen_hang WHERE trang_thai = 1 AND (id_chi_nhanh_gui = ? OR id_chi_nhanh_nhan = ?)", id, id);
            if (phieu > 0) con.add(phieu + " phiếu chuyển hàng đang đi");
            if (!con.isEmpty()) throw ApiException.conflict("Chưa ngừng được " + cn.get("ten") + ": còn " + String.join(", ", con) + ".");
        }
        jdbc.update("UPDATE chi_nhanh SET trang_thai = ?, ngay_cap_nhat = GETDATE() WHERE id = ?", dangMo ? 0 : 1, id);
        return danhSach();
    }

    /* ===================== Nhân viên ===================== */

    @Transactional(readOnly = true)
    public List<Map<String, Object>> nhanVien() {
        Map<Integer, Integer> thuoc = kho.nhanVienTheoChiNhanh();
        Integer chinh = kho.idChinh();
        List<Map<String, Object>> kq = new ArrayList<>();
        for (NhanVien n : nhanVienRepo.findByTrangThaiOrderByHoTenAsc(NhanVien.HOAT_DONG)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", n.getId());
            m.put("ma", n.getMaNhanVien());
            m.put("hoTen", n.getHoTen());
            m.put("vaiTro", n.getVaiTro() == null ? null : n.getVaiTro().getTenVaiTro());
            m.put("idChiNhanh", thuoc.getOrDefault(n.getId(), chinh));
            kq.add(m);
        }
        return kq;
    }

    /**
     * Chuyển nhân viên sang chi nhánh khác. Đang giữ ca hoặc còn hóa đơn chờ thì phải xong trước, vì két tiền và hàng đã giữ là của
     * chi nhánh cũ. Lịch làm sắp tới trùng ca với người ở chi nhánh mới cũng phải xếp lại trước (mỗi ca mỗi chi nhánh một nhân viên).
     */
    @Transactional
    public List<Map<String, Object>> chuyenNhanVien(Integer idNv, Integer idCn) {
        NhanVien nv = idNv == null ? null : nhanVienRepo.findById(idNv).orElse(null);
        if (nv == null) throw ApiException.notFound("Không tìm thấy nhân viên.");
        KhoChiNhanh.ChiNhanh cn = dangMo(idCn);
        Integer moi = kho.chuan(cn.id());
        if (java.util.Objects.equals(moi, kho.cuaNhanVien(idNv))) return nhanVien();
        if (so("SELECT COUNT(*) FROM giao_ca WHERE id_nhan_vien = ? AND trang_thai = 1", idNv) > 0) {
            throw ApiException.conflict(nv.getHoTen() + " đang trong ca. Giao ca xong rồi mới chuyển chi nhánh.");
        }
        if (so("SELECT COUNT(*) FROM hoa_don WHERE id_nhan_vien = ? AND loai_hoa_don = 1 AND trang_thai = 1", idNv) > 0) {
            throw ApiException.conflict(nv.getHoTen() + " còn hóa đơn chờ ở quầy. Thanh toán hoặc hủy rồi mới chuyển chi nhánh.");
        }
        Integer chinh = kho.idChinh();
        List<String> trung = jdbc.queryForList("SELECT DISTINCT c.ten_ca + N' ngày ' + CONVERT(varchar(10), a.ngay_lam, 103) + N' (' + k.ho_ten + N')' "
                + "FROM lich_lam_viec a JOIN lich_lam_viec b ON b.ngay_lam = a.ngay_lam AND b.id_ca_lam_viec = a.id_ca_lam_viec AND b.id_nhan_vien <> a.id_nhan_vien "
                + "JOIN ca_lam_viec c ON c.id = a.id_ca_lam_viec JOIN nhan_vien k ON k.id = b.id_nhan_vien "
                + "LEFT JOIN nhan_vien_chi_nhanh m ON m.id_nhan_vien = b.id_nhan_vien "
                + "WHERE a.id_nhan_vien = ? AND a.ngay_lam >= ? AND ISNULL(m.id_chi_nhanh, ?) = ?", String.class,
                idNv, java.sql.Date.valueOf(LocalDate.now()), chinh, cn.id());
        if (!trung.isEmpty()) {
            throw ApiException.conflict("Lịch làm của " + nv.getHoTen() + " trùng với người ở " + cn.ten() + ": "
                    + String.join("; ", trung.subList(0, Math.min(3, trung.size()))) + (trung.size() > 3 ? " và " + (trung.size() - 3) + " ca nữa" : "")
                    + ". Xếp lại lịch rồi chuyển.");
        }
        jdbc.update("DELETE FROM nhan_vien_chi_nhanh WHERE id_nhan_vien = ?", idNv);
        if (moi != null) jdbc.update("INSERT INTO nhan_vien_chi_nhanh (id_nhan_vien, id_chi_nhanh) VALUES (?, ?)", idNv, moi);
        return nhanVien();
    }

    KhoChiNhanh.ChiNhanh dangMo(Integer idCn) {
        return kho.dangHoatDong().stream().filter(c -> c.id().equals(idCn)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Chi nhánh không tồn tại hoặc đã ngừng."));
    }

    /* ===================== Tồn kho ===================== */

    /** Mỗi biến thể còn bao nhiêu ở từng chi nhánh: { chiNhanh: [{id, ten}], ds: [{id, ma, tenSanPham, phanLoai, tong, dangChuyen, ton: {idChiNhanh: số}}] }. */
    @Transactional(readOnly = true)
    public Map<String, Object> tonKho() {
        List<KhoChiNhanh.ChiNhanh> cns = kho.dangHoatDong();
        Map<Integer, ToIntFunction<SanPhamChiTiet>> ton = new LinkedHashMap<>();
        for (KhoChiNhanh.ChiNhanh c : cns) ton.put(c.id(), kho.tonTheo(c.chinh() ? null : c.id()));
        Map<Integer, Integer> dangChuyen = new LinkedHashMap<>();
        jdbc.query("SELECT d.id_san_pham_chi_tiet, SUM(d.so_luong) FROM phieu_chuyen_hang_chi_tiet d JOIN phieu_chuyen_hang p ON p.id = d.id_phieu "
                + "WHERE p.trang_thai = 1 GROUP BY d.id_san_pham_chi_tiet", r -> {
            dangChuyen.put(r.getInt(1), r.getInt(2));
        });
        List<Map<String, Object>> ds = new ArrayList<>();
        for (SanPhamChiTiet c : spctRepo.findAll()) {
            if (c.getSanPham() == null) continue;
            int tong = c.getSoLuongTon() == null ? 0 : c.getSoLuongTon();
            boolean dangBan = BanHangService.dangBan(c);
            if (!dangBan && tong == 0) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("ma", c.getMaSpct());
            m.put("tenSanPham", c.getSanPham().getTenSanPham());
            m.put("phanLoai", BanHangService.phanLoai(c));
            m.put("dangBan", dangBan);
            m.put("tong", tong);
            m.put("dangChuyen", dangChuyen.getOrDefault(c.getId(), 0));
            Map<Integer, Integer> t = new LinkedHashMap<>();
            ton.forEach((id, f) -> t.put(id, f.applyAsInt(c)));
            m.put("ton", t);
            ds.add(m);
        }
        ds.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("tenSanPham"))).thenComparing(m -> String.valueOf(m.get("ma"))));
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("chiNhanh", cns.stream().map(c -> Map.of("id", c.id(), "ten", c.ten(), "chinh", c.chinh())).toList());
        kq.put("ds", ds);
        return kq;
    }

    private int so(String sql, Object... thamSo) {
        Integer n = jdbc.queryForObject(sql, Integer.class, thamSo);
        return n == null ? 0 : n;
    }

    static String gon(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }
}
