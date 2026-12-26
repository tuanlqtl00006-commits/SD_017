package com.footstyle.demo.service;

import com.footstyle.demo.exception.ApiException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Mã hóa đơn = số lớn nhất + 1, nên hai đơn tạo cùng lúc lấy trùng mã và CSDL từ chối đơn sau. Đơn bị từ chối đã hủy trọn giao dịch
 * nên làm lại là an toàn: chờ một chút rồi chạy lại với mã kế tiếp, khách không phải bấm lại. Gọi ở controller (NGOÀI giao dịch).
 */
public final class ThuLai {

    static final int SO_LAN = 12;

    private ThuLai() {
    }

    public static <T> T khiTrungMa(Supplier<T> viec) {
        for (int lan = 1; ; lan++) {
            try {
                return viec.get();
            } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
                if (lan >= SO_LAN) throw e;
            } catch (ApiException e) {
                if (lan >= SO_LAN || !"TRUNG_MA".equals(e.getCode())) throw e;
            }
            try {
                Thread.sleep(ThreadLocalRandom.current().nextInt(5, 20 + 15 * lan));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw ApiException.conflict("Thao tác bị gián đoạn. Vui lòng thử lại.");
            }
        }
    }
}
