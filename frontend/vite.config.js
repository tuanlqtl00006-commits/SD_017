import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue({
      template: {
        transformAssetUrls: {
          includeAbsolute: false,
        },
      },
    }),
  ],
  // jsqr (đọc mã QR căn cước) chỉ được nạp khi bấm "Quét căn cước": khai báo sẵn để Vite biên dịch ngay lúc khởi động,
  // tránh lỗi "Outdated Optimize Dep" / "Failed to fetch dynamically imported module" ở lần quét đầu tiên khi chạy npm run dev.
  optimizeDeps: {
    include: ['jsqr'],
  },
  // Kiểm thử: npm test (vitest + jsdom)
  test: {
    environment: 'jsdom',
    include: ['tests/**/*.test.js'],
  },
  server: {
    port: 5173,
    // Biên dịch sẵn mọi file giao diện ngay khi chạy npm run dev: lần mở đầu / F5 / nhân bản tab không phải chờ Vite
    // biên dịch gần 200 file lúc trình duyệt xin (trước đây trang trắng ~8,7 giây ở lần mở đầu)
    warmup: {
      clientFiles: ['./src/main.js', './src/**/*.vue'],
    },
    // Cho điện thoại cùng mạng Wi-Fi mở web bằng IP máy tính (quét QR thanh toán giả lập)
    host: true,
    proxy: {
      '/api': {
        // Backend mặc định ở cổng 8081; đổi bằng biến môi trường VITE_API_TARGET nếu backend chạy cổng khác.
        // Dùng 127.0.0.1 (không dùng "localhost"): trên Windows "localhost" thử IPv6 ::1 trước, backend chỉ nghe IPv4
        // nên mỗi lần gọi API mất thêm ~0,2 giây; 127.0.0.1 nối thẳng (đo được ~0,03 giây / lần thay vì ~0,23 giây)
        target: process.env.VITE_API_TARGET || 'http://127.0.0.1:8081',
        changeOrigin: true,
        secure: false,
      }
    }
  }
})
