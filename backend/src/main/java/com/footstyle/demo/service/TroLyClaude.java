package com.footstyle.demo.service;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Gọi Claude API (thư viện chính thức anthropic-java) cho trợ lý. Chưa có khóa (app.ai.khoa trống) thì {@link #bat()} = false và trợ lý
 * trả lời theo luật như trước. Lỗi, quá giờ, hết lượt trong ngày hay câu trả lời không dùng được đều trả rỗng để nơi gọi dùng luật thay,
 * nên chat không bao giờ đứng vì dịch vụ bên ngoài.
 */
@Component
public class TroLyClaude {

    private static final Logger log = LoggerFactory.getLogger(TroLyClaude.class);
    /** Số câu hỏi gửi đi cùng lúc; đông hơn thì câu sau trả lời theo luật, không xếp hàng chờ. */
    static final int CUNG_LUC = 6;
    /** Gọi lỗi thì nghỉ một lúc rồi mới gọi lại, để khách sau không phải chờ hết giờ: sai khóa / hết tiền nghỉ lâu hơn lỗi mạng. */
    static final Duration NGHI_LOI_KHOA = Duration.ofMinutes(5);
    static final Duration NGHI_LOI_MANG = Duration.ofSeconds(30);

    /** Một lượt trong cuộc chat gửi kèm để Claude hiểu ngữ cảnh. */
    public record Luot(boolean nguoiHoi, String noiDung) {
    }

    private final AnthropicClient client;
    private final String moHinh;
    private final int toiDaMoiNgay;
    private final Semaphore cho = new Semaphore(CUNG_LUC);
    private Clock dongHo = Clock.systemDefaultZone();
    private LocalDate ngayDem;
    private int daGoi;
    private volatile Instant nghiDen = Instant.EPOCH;
    private volatile String loiCuoi;
    private volatile Instant loiLuc;
    private volatile Instant chayDuocLuc;

    @Autowired
    public TroLyClaude(@Value("${app.ai.khoa:}") String khoa, @Value("${app.ai.mo-hinh:claude-opus-5-6}") String moHinh,
                       @Value("${app.ai.toi-da-moi-ngay:100}") int toiDaMoiNgay, @Value("${app.ai.cho-toi-da-giay:15}") int choToiDaGiay,
                       @Value("${app.ai.dia-chi:}") String diaChi) {
        this.moHinh = moHinh.trim();
        this.toiDaMoiNgay = toiDaMoiNgay;
        if (khoa.isBlank()) {
            this.client = null;
            return;
        }
        AnthropicOkHttpClient.Builder b = AnthropicOkHttpClient.builder().apiKey(khoa.trim())
                .timeout(Duration.ofSeconds(choToiDaGiay)).maxRetries(0); // khách đang chờ: lỗi thì trả lời theo luật ngay, không thử lại
        if (!diaChi.isBlank()) b.baseUrl(diaChi.trim());
        this.client = b.build();
        log.info("Trợ lý AI dùng Claude ({}), tối đa {} câu mỗi ngày.", this.moHinh, toiDaMoiNgay);
    }

    void datDongHo(Clock dongHo) {
        this.dongHo = dongHo;
    }

    /** Cho trang Cài đặt → Trợ lý AI. loi: lần gọi gần nhất bị lỗi gì (null nếu lần gần nhất chạy được hoặc chưa gọi lần nào). */
    public record TrangThai(boolean bat, String moHinh, int daDungHomNay, int toiDaMoiNgay, String loi, Instant loiLuc, Instant chayDuocLuc) {
    }

    public synchronized TrangThai trangThai() {
        return new TrangThai(bat(), moHinh, LocalDate.now(dongHo).equals(ngayDem) ? daGoi : 0, toiDaMoiNgay, loiCuoi, loiLuc, chayDuocLuc);
    }

    record ThuKetNoi(String traLoi) {
    }

    /** Quản lý bấm "Thử kết nối": bỏ thời gian nghỉ sau lỗi rồi gọi thật một câu ngắn (tính vào số câu trong ngày). */
    public TrangThai thu() {
        nghiDen = Instant.EPOCH;
        hoi(ThuKetNoi.class, "Đây là câu thử kết nối.", List.of(new Luot(true, "Trả lời đúng một chữ: ok")));
        return trangThai();
    }

    private void ghiLoi(String loi) {
        loiCuoi = loi;
        loiLuc = dongHo.instant();
    }

    /** Lý do dễ hiểu cho quản lý (Claude báo hết tiền bằng lỗi 400, nên phải đọc cả câu báo). */
    static String lyDo(int ma, String cau) {
        String c = cau == null ? "" : cau.toLowerCase(java.util.Locale.ROOT);
        if (ma == 402 || c.contains("credit balance")) return "Tài khoản Claude API hết tiền. Nạp thêm ở mục Billing trên platform.claude.com.";
        if (ma == 401) return "Khóa API không đúng hoặc đã bị thu hồi.";
        if (ma == 403) return "Khóa API không được phép dùng mô hình này.";
        if (ma == 404) return "Không tìm thấy mô hình đã chọn. Kiểm tra dòng app.ai.mo-hinh.";
        if (ma == 429) return "Gọi quá nhanh hoặc vượt hạn mức của tài khoản Claude API.";
        if (ma >= 500) return "Máy chủ Claude đang bận hoặc gặp sự cố.";
        return "Claude từ chối yêu cầu (mã " + ma + ").";
    }

    /** Có khóa API không. */
    public boolean bat() {
        return client != null;
    }

    /**
     * Hỏi Claude, nhận câu trả lời đúng dạng {@code kieu}. {@code heThong} (hướng dẫn + dữ liệu cửa hàng) giống nhau giữa các khách nên được
     * lưu đệm phía Claude, câu sau trong vài phút rẻ và nhanh hơn. Lượt cuối của {@code luot} phải là câu đang hỏi.
     */
    public <T> Optional<T> hoi(Class<T> kieu, String heThong, List<Luot> luot) {
        if (client == null || dongHo.instant().isBefore(nghiDen) || !cho.tryAcquire()) return Optional.empty();
        try {
            if (!conLuot()) return Optional.empty();
            MessageCreateParams.Builder b = MessageCreateParams.builder().model(moHinh).maxTokens(8000L)
                    .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
                    .systemOfBetaTextBlockParams(List.of(BetaTextBlockParam.builder().text(heThong)
                            .cacheControl(BetaCacheControlEphemeral.builder().build()).build()));
            for (Luot l : luot) {
                if (l.nguoiHoi()) b.addUserMessage(l.noiDung());
                else b.addAssistantMessage(l.noiDung());
            }
            StructuredMessage<T> kq = client.beta().messages().create(b.outputConfig(kieu, BetaOutputConfig.Effort.LOW).build());
            log.debug("Claude: vào {}, đệm {}, ra {} token", kq.usage().inputTokens(), kq.usage().cacheReadInputTokens().orElse(0L),
                    kq.usage().outputTokens());
            if (!BetaStopReason.END_TURN.equals(kq.stopReason().orElse(null))) {
                log.warn("Claude không trả lời trọn câu ({}), dùng câu trả lời theo luật.", kq.stopReason().orElse(null));
                ghiLoi("Claude không trả lời trọn câu.");
                return Optional.empty();
            }
            Optional<T> dap = kq.content().stream().flatMap(k -> k.text().stream()).reduce((truoc, sau) -> sau).map(k -> k.text());
            chayDuocLuc = dongHo.instant();
            loiCuoi = null;
            return dap;
        } catch (AnthropicServiceException e) {
            boolean loiKhoa = e.statusCode() == 400 || e.statusCode() == 401 || e.statusCode() == 402 || e.statusCode() == 403 || e.statusCode() == 404;
            nghiDen = dongHo.instant().plus(loiKhoa ? NGHI_LOI_KHOA : NGHI_LOI_MANG);
            log.warn("Claude báo lỗi {}, dùng câu trả lời theo luật: {}", e.statusCode(), e.getMessage());
            ghiLoi(lyDo(e.statusCode(), e.getMessage()));
            return Optional.empty();
        } catch (AnthropicException e) {
            nghiDen = dongHo.instant().plus(NGHI_LOI_MANG);
            log.warn("Chưa gọi được Claude, dùng câu trả lời theo luật: {}", e.getMessage());
            ghiLoi("Không kết nối được tới Claude (mất mạng hoặc chờ quá lâu).");
            return Optional.empty();
        } catch (RuntimeException e) {
            log.warn("Câu trả lời của Claude không đọc được, dùng câu trả lời theo luật: {}", e.getMessage());
            ghiLoi("Câu trả lời của Claude không đúng dạng.");
            return Optional.empty();
        } finally {
            cho.release();
        }
    }

    /** Trang chat công khai: chặn số câu mỗi ngày để không ai spam làm tốn tiền. */
    private synchronized boolean conLuot() {
        LocalDate nay = LocalDate.now(dongHo);
        if (!nay.equals(ngayDem)) {
            ngayDem = nay;
            daGoi = 0;
        }
        if (daGoi >= toiDaMoiNgay) return false;
        if (++daGoi == toiDaMoiNgay) log.warn("Đã dùng hết {} câu hỏi AI của hôm nay, trợ lý trả lời theo luật tới hết ngày.", toiDaMoiNgay);
        return true;
    }
}
