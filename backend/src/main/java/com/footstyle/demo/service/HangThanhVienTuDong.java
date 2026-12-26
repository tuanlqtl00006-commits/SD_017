package com.footstyle.demo.service;

import com.footstyle.demo.exception.ApiException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tự tặng phiếu ưu đãi hạng thành viên, khi quản lý bật "Tự tặng phiếu mỗi tháng" ở Cài đặt → Hạng thành viên (mặc định tắt).
 * Mỗi giờ xem một lần, chỉ tặng từ 8:00 đến 21:00 để không gửi thư ban đêm: đầu tháng mọi khách đạt hạng có phiếu mới, trong tháng ai
 * vừa lên hạng cũng nhận được. Không đặt đúng một giờ cố định, nên máy chủ tắt vào lúc đó thì lần chạy sau vẫn tặng bù.
 * Tặng qua {@link HangThanhVienService#tangPhieu()} như khi bấm nút: đã nhận trong tháng thì không nhận trùng.
 */
@Component
@RequiredArgsConstructor
public class HangThanhVienTuDong {

    private static final Logger log = LoggerFactory.getLogger(HangThanhVienTuDong.class);
    static final LocalTime TU_GIO = LocalTime.of(8, 0);
    static final LocalTime DEN_GIO = LocalTime.of(21, 0);

    private final CaiDatHangThanhVien caiDat;
    private final HangThanhVienService service;
    private final SuKienService suKien;

    @Scheduled(initialDelay = 2 * 60_000L, fixedDelay = 60 * 60_000L)
    public void chay() {
        chay(LocalTime.now(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    /** Số khách vừa được tặng (0: đang tắt, ngoài giờ, hoặc không còn ai chưa nhận). */
    int chay(LocalTime gio) {
        CaiDatHangThanhVien.CaiDat c = caiDat.lay();
        if (!c.bat() || !c.tuTang() || gio.isBefore(TU_GIO) || !gio.isBefore(DEN_GIO)) return 0;
        try {
            Map<String, Object> kq = service.tangPhieu();
            int so = (Integer) kq.get("tongKhach");
            log.info("Tự tặng phiếu hạng thành viên cho {} khách.", so);
            if (suKien != null) suKien.bao(Set.of(ChuDeSuKien.PHIEU_GIAM_GIA), null); // màn đang mở tự tải lại
            return so;
        } catch (ApiException e) {
            return 0; // mọi khách đạt hạng đã nhận phiếu tháng này
        } catch (RuntimeException e) {
            log.warn("Chưa tự tặng được phiếu hạng thành viên, giờ sau thử lại: {}", e.getMessage());
            return 0;
        }
    }
}
