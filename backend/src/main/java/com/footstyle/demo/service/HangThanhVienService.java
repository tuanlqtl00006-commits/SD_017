package com.footstyle.demo.service;

import com.footstyle.demo.dto.PhieuGiamGiaRequest;
import com.footstyle.demo.dto.PhieuGiamGiaResponse;
import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.KhachHang;
import com.footstyle.demo.entity.PhieuGiamGia;
import com.footstyle.demo.entity.PhieuGiamGiaKhachHang;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.KhachHangRepository;
import com.footstyle.demo.repository.PhieuGiamGiaKhachHangRepository;
import com.footstyle.demo.repository.PhieuGiamGiaRepository;
import com.footstyle.demo.service.CaiDatHangThanhVien.CaiDat;
import com.footstyle.demo.service.CaiDatHangThanhVien.Hang;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hạng thành viên. Không có cột hạng / điểm trong CSDL (không đổi SQL): luôn tính lại từ các đơn đang ở trạng thái Hoàn thành,
 * nên đơn vừa hoàn thành là lên điểm ngay, đơn chuyển sang Hoàn tiền là tự trừ lại.
 * <ul>
 *   <li>Chi tiêu = tiền hàng đã trừ giảm giá, không tính phí vận chuyển (cùng cách tính doanh thu, xem {@link DoanhThu}).</li>
 *   <li>Hạng xét theo tổng chi tiêu từ trước tới nay, hoặc chỉ 12 tháng gần nhất nếu quản lý bật (khi đó lâu không mua thì tụt hạng).</li>
 *   <li>Điểm tích lũy = tổng chi tiêu từ trước tới nay / 10.000 ₫, bỏ phần lẻ. Điểm không đổi ra tiền mặt, chỉ đổi lấy phiếu giảm giá cá nhân;
 *       số điểm đã đổi nằm ngay trong mã phiếu (DIEM500K12N1 = khách 12 đổi 500 điểm, lần 1) nên không cần thêm cột.</li>
 *   <li>Ưu đãi của hạng phát bằng phiếu giảm giá CÁ NHÂN sẵn có, nên quầy và web dùng được ngay theo luật phiếu hiện tại.
 *       Mỗi khách nhận một phiếu cho một hạng trong một tháng; trong tháng lên hạng cao hơn thì được nhận thêm phiếu của hạng mới.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class HangThanhVienService {

    /** Bao nhiêu đồng chi tiêu được 1 điểm. */
    public static final long TIEN_MOT_DIEM = 10_000L;

    /** Mã phiếu ưu đãi: HV + mã hạng + năm tháng, lần tặng bổ sung trong tháng thêm L2, L3... (vd HVBAC2612, HVBAC2612L2). */
    private static final Pattern MA_PHIEU_HANG = Pattern.compile("HV([A-Z]+?)(\\d{4})(?:L\\d+)?");
    /** Mã phiếu đổi điểm: DIEM + số điểm + K + id khách + N + lần đổi. */
    private static final Pattern MA_PHIEU_DIEM = Pattern.compile("DIEM(\\d{1,6})K(\\d{1,8})N(\\d{1,4})");
    /** Các mức đổi điểm; tiền giảm = số điểm x giá trị một điểm (cài đặt), đơn tối thiểu = 10 lần tiền giảm. */
    static final List<Integer> GOI_DIEM = List.of(500, 1000, 2000);
    static final int DON_TOI_THIEU_GAP = 10;
    private static final DateTimeFormatter NAM_THANG = DateTimeFormatter.ofPattern("yyMM");

    private final CaiDatHangThanhVien caiDat;
    private final HoaDonRepository hoaDonRepo;
    private final KhachHangRepository khachHangRepo;
    private final PhieuGiamGiaRepository phieuRepo;
    private final PhieuGiamGiaKhachHangRepository phieuKhRepo;
    private final PhieuGiamGiaService phieuService;

    /** Mua hàng của một khách: tongDon, chiTieu trong thời gian xét hạng; tichLuy là tổng tiền hàng từ trước tới nay (tính điểm). */
    record MuaHang(int tongDon, long chiTieu, long tichLuy) {
        static final MuaHang CHUA_MUA = new MuaHang(0, 0, 0);

        long diem() {
            return tichLuy / TIEN_MOT_DIEM;
        }
    }

    /** Giờ hiện tại (test thay được). */
    LocalDateTime bayGio() {
        return LocalDateTime.now();
    }

    /* ===================== Tính hạng ===================== */

    private Map<Integer, MuaHang> chiTieuTheoKhach(CaiDat c) {
        Map<Integer, MuaHang> kq = new HashMap<>();
        for (Object[] r : hoaDonRepo.chiTieuTheoKhach(HoaDon.HOAN_THANH)) {
            long tien = tienHang(r);
            // Xét theo 12 tháng: số đơn / chi tiêu để 0 trước, vòng dưới điền phần trong 12 tháng
            kq.put(((Number) r[0]).intValue(), c.xet12Thang() ? new MuaHang(0, 0, tien) : new MuaHang((int) so(r[1]), tien, tien));
        }
        if (c.xet12Thang()) {
            for (Object[] r : hoaDonRepo.chiTieuTheoKhachTu(HoaDon.HOAN_THANH, bayGio().minusMonths(12))) {
                long tien = tienHang(r);
                kq.compute(((Number) r[0]).intValue(), (id, cu) -> new MuaHang((int) so(r[1]), tien, cu == null ? tien : cu.tichLuy()));
            }
        }
        return kq;
    }

    private static long tienHang(Object[] r) {
        return Math.max(0, so(r[2]) - so(r[3]));
    }

    private static long so(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    /** Hạng cao nhất mà chiTieu đạt được; -1 = chưa đạt hạng nào (Thành viên). */
    static int viTriHang(CaiDat c, long chiTieu) {
        int kq = -1;
        for (int i = 0; i < c.hang().size(); i++) if (chiTieu >= c.hang().get(i).tuTien()) kq = i;
        return kq;
    }

    private static Map<String, Object> moTa(CaiDat c, MuaHang m) {
        int i = viTriHang(c, m.chiTieu());
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("maHang", i < 0 ? CaiDatHangThanhVien.MA_CO_BAN : c.hang().get(i).ma());
        kq.put("tenHang", i < 0 ? CaiDatHangThanhVien.TEN_CO_BAN : c.hang().get(i).ten());
        kq.put("chiTieu", m.chiTieu());
        kq.put("diem", m.diem());
        kq.put("tongDon", m.tongDon());
        return kq;
    }

    /** Hạng của mọi khách đã có đơn hoàn thành (khách không có trong danh sách là "Thành viên", 0 điểm). Đang tắt thì danh sách rỗng. */
    @Transactional(readOnly = true)
    public Map<String, Object> tatCa() {
        CaiDat c = caiDat.lay();
        List<Map<String, Object>> ds = new ArrayList<>();
        if (c.bat()) {
            chiTieuTheoKhach(c).forEach((id, m) -> {
                Map<String, Object> dong = new LinkedHashMap<>();
                dong.put("idKhachHang", id);
                dong.putAll(moTa(c, m));
                ds.add(dong);
            });
        }
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("bat", c.bat());
        kq.put("khach", ds);
        return kq;
    }

    /** Hạng của một khách kèm hạng kế tiếp và bảng các hạng (trang tài khoản của khách). Đang tắt thì chỉ trả { bat: false }. */
    @Transactional(readOnly = true)
    public Map<String, Object> cuaKhach(Integer idKhach) {
        CaiDat c = caiDat.lay();
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("bat", c.bat());
        if (!c.bat()) return kq;
        MuaHang m = chiTieuTheoKhach(c).getOrDefault(idKhach, MuaHang.CHUA_MUA);
        kq.putAll(moTa(c, m));
        kq.put("xet12Thang", c.xet12Thang());
        kq.put("doiDiem", moTaDoiDiem(c, m, idKhach));
        kq.put("tienMotDiem", TIEN_MOT_DIEM);
        int i = viTriHang(c, m.chiTieu());
        Map<String, Object> tiep = null;
        if (i + 1 < c.hang().size()) {
            Hang h = c.hang().get(i + 1);
            tiep = new LinkedHashMap<>();
            tiep.put("tenHang", h.ten());
            tiep.put("tuTien", h.tuTien());
            tiep.put("conThieu", h.tuTien() - m.chiTieu());
        }
        kq.put("tiepTheo", tiep);
        kq.put("cacHang", c.hang());
        return kq;
    }

    /* ===================== Đổi điểm lấy phiếu ===================== */

    /** Số điểm khách đã đổi, đọc từ mã các phiếu đổi điểm của chính khách đó. */
    private long diemDaDoi(Integer idKhach) {
        long tong = 0;
        for (PhieuGiamGia p : phieuRepo.findByMaPhieuStartingWith("DIEM")) {
            Matcher m = MA_PHIEU_DIEM.matcher(p.getMaPhieu().trim());
            if (m.matches() && String.valueOf(idKhach).equals(m.group(2))) tong += Long.parseLong(m.group(1));
        }
        return tong;
    }

    /** { diemDaDoi, diemConLai, giaTriDiem, soNgayHan, goi: [{ diem, giam, donToiThieu, duDiem }] }; null khi cửa hàng không cho đổi điểm. */
    private Map<String, Object> moTaDoiDiem(CaiDat c, MuaHang m, Integer idKhach) {
        if (c.giaTriDiem() <= 0) return null;
        long daDoi = diemDaDoi(idKhach);
        long con = Math.max(0, m.diem() - daDoi); // đơn đã tính điểm rồi hoàn tiền: điểm có thể ít hơn số đã đổi
        List<Map<String, Object>> goi = new ArrayList<>();
        for (int d : GOI_DIEM) {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("diem", d);
            g.put("giam", d * c.giaTriDiem());
            g.put("donToiThieu", d * c.giaTriDiem() * DON_TOI_THIEU_GAP);
            g.put("duDiem", con >= d);
            goi.add(g);
        }
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("diemDaDoi", daDoi);
        kq.put("diemConLai", con);
        kq.put("giaTriDiem", c.giaTriDiem());
        kq.put("soNgayHan", c.soNgayHan());
        kq.put("goi", goi);
        return kq;
    }

    /**
     * Khách đổi điểm lấy một phiếu giảm giá cá nhân. Khóa dòng khách trước khi đếm điểm, nên bấm nhiều lần cùng lúc cũng không tiêu quá
     * số điểm đang có. Trả hạng / điểm mới của khách kèm mã phiếu vừa đổi.
     */
    @Transactional
    public Map<String, Object> doiDiem(Integer idKhach, Integer diem) {
        KhachHang k = khachHangRepo.khoaTheoId(idKhach).orElseThrow(() -> ApiException.badRequest("Không tìm thấy tài khoản khách hàng."));
        CaiDat c = caiDat.lay();
        if (!c.bat() || c.giaTriDiem() <= 0) throw ApiException.conflict("Cửa hàng hiện không áp dụng đổi điểm.");
        if (!Integer.valueOf(1).equals(k.getTrangThai())) throw ApiException.conflict("Tài khoản đang ngừng hoạt động, không đổi được điểm.");
        if (diem == null || !GOI_DIEM.contains(diem)) throw ApiException.badRequest("Vui lòng chọn mức đổi điểm.");
        long con = Math.max(0, chiTieuTheoKhach(c).getOrDefault(idKhach, MuaHang.CHUA_MUA).diem() - diemDaDoi(idKhach));
        if (con < diem) throw ApiException.conflict("Bạn còn " + con + " điểm, chưa đủ để đổi mức " + diem + " điểm.");
        long giam = diem * c.giaTriDiem();
        String goc = "DIEM" + diem + "K" + idKhach + "N";
        int lan = 1;
        while (phieuRepo.existsByMaPhieuIgnoreCase(goc + lan)) lan++;
        LocalDateTime luc = bayGio();
        PhieuGiamGiaResponse p = phieuService.them(new PhieuGiamGiaRequest(goc + lan, "Đổi " + diem + " điểm thành viên", "CA_NHAN", "TIEN_MAT",
                giam, null, giam * DON_TOI_THIEU_GAP, null, null, luc, luc.plusDays(c.soNgayHan()), List.of(idKhach)));
        Map<String, Object> kq = cuaKhach(idKhach);
        kq.put("maPhieu", p.ma());
        return kq;
    }

    /* ===================== Cài đặt (quản lý) ===================== */

    /** Cài đặt đang dùng, kèm số khách mỗi hạng và số khách chưa nhận phiếu ưu đãi tháng này. */
    @Transactional(readOnly = true)
    public Map<String, Object> xemCaiDat() {
        CaiDat c = caiDat.lay();
        int[] soKhach = new int[c.hang().size()];
        Map<Integer, MuaHang> mua = chiTieuTheoKhach(c);
        for (KhachHang k : khachHangRepo.findByTrangThaiOrderByHoTenAsc(1)) {
            int i = viTriHang(c, mua.getOrDefault(k.getId(), MuaHang.CHUA_MUA).chiTieu());
            if (i >= 0) soKhach[i]++;
        }
        List<List<Integer>> chuaNhan = khachChuaNhan(c, mua);
        List<Map<String, Object>> ds = new ArrayList<>();
        for (int i = 0; i < c.hang().size(); i++) {
            Hang h = c.hang().get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ma", h.ma());
            m.put("ten", h.ten());
            m.put("tuTien", h.tuTien());
            m.put("phanTram", h.phanTram());
            m.put("giamToiDa", h.giamToiDa());
            m.put("donToiThieu", h.donToiThieu());
            m.put("soKhach", soKhach[i]);
            m.put("chuaNhan", chuaNhan.get(i).size());
            ds.add(m);
        }
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("bat", c.bat());
        kq.put("soNgayHan", c.soNgayHan());
        kq.put("tuTang", c.tuTang());
        kq.put("xet12Thang", c.xet12Thang());
        kq.put("giaTriDiem", c.giaTriDiem());
        kq.put("tienMotDiem", TIEN_MOT_DIEM);
        kq.put("capNhatLuc", caiDat.capNhatLuc());
        kq.put("hang", ds);
        return kq;
    }

    /** Khách đang hoạt động, theo từng hạng, mà tháng này chưa nhận phiếu của hạng đó hoặc hạng cao hơn. */
    private List<List<Integer>> khachChuaNhan(CaiDat c, Map<Integer, MuaHang> mua) {
        Map<Integer, Integer> daNhan = hangDaNhanThangNay(c);
        List<List<Integer>> kq = new ArrayList<>();
        for (int i = 0; i < c.hang().size(); i++) kq.add(new ArrayList<>());
        for (KhachHang k : khachHangRepo.findByTrangThaiOrderByHoTenAsc(1)) {
            int i = viTriHang(c, mua.getOrDefault(k.getId(), MuaHang.CHUA_MUA).chiTieu());
            if (i >= 0 && daNhan.getOrDefault(k.getId(), -1) < i) kq.get(i).add(k.getId());
        }
        return kq;
    }

    /** { idKhach -> vị trí hạng cao nhất đã nhận phiếu trong tháng này }, đọc từ mã các phiếu đã tặng. */
    private Map<Integer, Integer> hangDaNhanThangNay(CaiDat c) {
        String thang = bayGio().format(NAM_THANG);
        Map<Integer, Integer> kq = new HashMap<>();
        for (PhieuGiamGia p : phieuRepo.findByMaPhieuStartingWith("HV")) {
            Matcher m = MA_PHIEU_HANG.matcher(p.getMaPhieu().trim());
            if (!m.matches() || !thang.equals(m.group(2))) continue;
            int viTri = -1;
            for (int i = 0; i < c.hang().size(); i++) if (c.hang().get(i).ma().equals(m.group(1))) viTri = i;
            if (viTri < 0) continue;
            for (PhieuGiamGiaKhachHang l : phieuKhRepo.findByIdPhieuGiamGia(p.getId())) {
                kq.merge(l.getIdKhachHang(), viTri, Math::max);
            }
        }
        return kq;
    }

    /**
     * Tặng phiếu ưu đãi tháng này cho khách chưa nhận: mỗi hạng một phiếu cá nhân, dùng được từ bây giờ tới hết hạn cài đặt.
     * Bấm lại trong tháng chỉ tặng cho khách mới đạt hạng, không tặng trùng. Thư báo phiếu gửi như khi tạo phiếu cá nhân.
     */
    @Transactional
    public Map<String, Object> tangPhieu() {
        CaiDat c = caiDat.lay();
        if (!c.bat()) throw ApiException.conflict("Hạng thành viên đang tắt, không tặng được phiếu ưu đãi.");
        LocalDateTime luc = bayGio();
        List<List<Integer>> chuaNhan = khachChuaNhan(c, chiTieuTheoKhach(c));
        List<Map<String, Object>> phieu = new ArrayList<>();
        int tong = 0;
        for (int i = 0; i < c.hang().size(); i++) {
            List<Integer> ids = chuaNhan.get(i);
            if (ids.isEmpty()) continue;
            Hang h = c.hang().get(i);
            PhieuGiamGiaResponse p = phieuService.them(new PhieuGiamGiaRequest(maMoi(h, luc),
                    "Ưu đãi hạng " + h.ten() + " tháng " + luc.format(DateTimeFormatter.ofPattern("MM/yyyy")),
                    "CA_NHAN", "PHAN_TRAM", h.phanTram(), h.giamToiDa(), h.donToiThieu(), null, null,
                    luc, luc.plusDays(c.soNgayHan()), ids));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tenHang", h.ten());
            m.put("maPhieu", p.ma());
            m.put("soKhach", ids.size());
            m.put("ketQuaMail", p.ketQuaMail());
            phieu.add(m);
            tong += ids.size();
        }
        if (phieu.isEmpty()) throw ApiException.conflict("Tháng này mọi khách đạt hạng đều đã nhận phiếu ưu đãi.");
        Map<String, Object> kq = new LinkedHashMap<>();
        kq.put("tongKhach", tong);
        kq.put("phieu", phieu);
        return kq;
    }

    private String maMoi(Hang h, LocalDateTime luc) {
        String goc = "HV" + h.ma() + luc.format(NAM_THANG);
        String ma = goc;
        for (int lan = 2; phieuRepo.existsByMaPhieuIgnoreCase(ma); lan++) ma = goc + "L" + lan;
        return ma;
    }
}
