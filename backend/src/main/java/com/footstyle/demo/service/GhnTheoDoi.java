package com.footstyle.demo.service;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.repository.HoaDonRepository;
import com.footstyle.demo.repository.LichSuHoaDonRepository;
import java.time.LocalDateTime;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hai đường nhận trạng thái GHN: GHN gọi về (webhook, cần máy chủ có địa chỉ công khai) và tự hỏi mỗi 10 phút (chạy cả khi web chỉ mở trên máy mình).
 */
@Component
@RequiredArgsConstructor
public class GhnTheoDoi {

    private static final Logger log = LoggerFactory.getLogger(GhnTheoDoi.class);
    static final int SO_NGAY = 60;

    private final GhnClient ghn;
    private final GhnService service;
    private final HoaDonRepository hoaDonRepo;
    private final LichSuHoaDonRepository lichSuRepo;
    private final SuKienService suKien;

    @Scheduled(initialDelay = 60_000L, fixedDelay = 10 * 60_000L)
    public void tuHoi() {
        if (!ghn.bat()) return;
        LocalDateTime luc = LocalDateTime.now();
        boolean doi = false;
        for (int tt : new int[] {HoaDon.CHO_LAY_HANG, HoaDon.DANG_GIAO}) {
            for (HoaDon hd : hoaDonRepo.findByTrangThaiAndNgayTaoBetween(tt, luc.minusDays(SO_NGAY), luc)) {
                VanDonGhn v = vanDon(hd);
                if (v == null || v.ketThuc()) continue;
                try {
                    doi |= service.capNhat(hd.getId());
                } catch (RuntimeException e) {
                    log.warn("Chưa cập nhật được vận đơn {} của {}: {}", v.ma(), hd.getMaHoaDon(), e.getMessage());
                    if (e instanceof ApiException a && a.getStatus().is5xxServerError()) return; // GHN đang lỗi: để lượt sau
                }
            }
        }
        if (doi && suKien != null) suKien.bao(Set.of(ChuDeSuKien.HOA_DON), null);
    }

    /**
     * GHN gọi về. Đường dẫn này công khai và GHN không ký tin, nên KHÔNG tin trạng thái ghi trong tin: chỉ lấy mã, đúng là vận đơn của mình
     * thì tự hỏi lại GHN bằng token của cửa hàng. Trả false: không phải đơn của mình.
     */
    public boolean ghnGoiVe(String maVanDon, String maDonCuaHang) {
        if (!ghn.bat() || maVanDon == null || maDonCuaHang == null) return false;
        HoaDon hd = hoaDonRepo.findFirstByMaHoaDonIgnoreCase(maDonCuaHang.split("-", 2)[0].trim()).orElse(null);
        VanDonGhn v = hd == null ? null : vanDon(hd);
        if (v == null || !v.ma().equalsIgnoreCase(maVanDon.trim())) return false;
        service.capNhat(hd.getId());
        return true;
    }

    private VanDonGhn vanDon(HoaDon hd) {
        return VanDonGhn.tu(lichSuRepo.findByHoaDon_IdOrderByThoiGianAscIdAsc(hd.getId()), ghn);
    }
}
