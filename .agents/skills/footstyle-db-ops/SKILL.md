---
name: footstyle-db-ops
description: >-
  Runbook for operating on the FootStyle SQL Server database (shop_cau_long_footstyle)
  in SD_017. Use when querying, safely deleting products/variants, resetting or seeding
  clean demo data, or verifying data integrity for orders, shifts, discounts, and stock.
---

# FootStyle SQL Server Operations (`shop_cau_long_footstyle`)

## 1. Connecting via `sqlcmd` (Windows)

- Always use `sqlcmd` directly (avoid `System.Data.SqlClient.SqlConnection` in PowerShell, which fails type initialization in the Windows sandbox).
- Default connection from `backend/src/main/resources/application.properties`:
  - Server: `localhost,1433` | DB: `shop_cau_long_footstyle` | User: `sa` | Password: `223600` (or `$env:DB_PASSWORD`).
- Required flags for SQL files containing Vietnamese text or filtered indexes:
  ```powershell
  sqlcmd -S localhost,1433 -d shop_cau_long_footstyle -U sa -P 223600 -C -I -f 65001 -i <path.sql>
  ```
  - `-C`: trust server certificate
  - `-I`: enable `QUOTED_IDENTIFIER` (required by filtered unique indexes)
  - `-f 65001`: UTF-8 encoding for Vietnamese characters

## 2. Clean Database Reset (Up to Current Date)

Run these two scripts in order from the workspace root:

1. Restore the clean baseline (35 tables, 48 rackets, 98 variants, 4 staff `NV01`/`NV03`–`NV05` with password `123456`, 41 customers):
   ```powershell
   sqlcmd -S localhost,1433 -U sa -P 223600 -C -I -f 65001 -i database\SD_17_du_lieu_day_du.sql
   ```
2. Refresh schedules, closed shifts through yesterday, active monthly vouchers/discounts, and realistic orders through today:
   ```powershell
   sqlcmd -S localhost,1433 -d shop_cau_long_footstyle -U sa -P 223600 -C -I -f 65001 -i database\SD_17_lam_moi_du_lieu_sach.sql
   ```

## 3. Safe Hard-Deletion of Products & Variants

Before deleting from `san_pham` or `san_pham_chi_tiet`:

1. Inspect referencing rows across all 4 FK tables: `hoa_don_chi_tiet`, `dot_giam_gia_chi_tiet`, `hinh_anh_san_pham`, `san_pham_chi_tiet`.
2. If any `hoa_don_chi_tiet` rows exist, inspect the parent `hoa_don` records:
   - Never delete an invoice that also contains unrelated products without explicit handling.
   - Always confirm with the user before deleting invoices (`hoa_don`) vs soft-disabling (`trang_thai = 0`).
3. Execute inside `SET XACT_ABORT ON; BEGIN TRAN; ... COMMIT TRAN;` in exact FK order:
   `lich_su_thanh_toan` -> `lich_su_hoa_don` -> `hoa_don_chi_tiet` -> `hoa_don` -> `dot_giam_gia_chi_tiet` -> `san_pham_chi_tiet` -> `hinh_anh_san_pham` -> `san_pham`.

## 4. FootStyle Data Invariants

- **`hoa_don.loai_hoa_don`**: `1` = Tại quầy (`phi_van_chuyen = 0`, `don_vi_van_chuyen = NULL`, recipient fields `NULL`); `2` = Trực tuyến (`phi_van_chuyen = 0` when `tong_tien >= 2000000`, otherwise `25000`).
- **`hoa_don.trang_thai`**: `0` Đã hủy, `1` Chờ xác nhận, `2` Đã xác nhận, `3` Chờ giao hàng, `4` Đang giao hàng, `5` Đã giao hàng, `6` Đã hoàn thành, `8` Giao hàng thất bại.
- **`giao_ca` rules** (`GiaoCaService`):
  - Quản lý (`NV01`) never opens/closes shifts; POS orders created by `NV01` with no open shift use `id_giao_ca = NULL`.
  - Keep all seeded/reset shifts closed (`trang_thai = 2`) through yesterday night (`tien_ban_giao = 1000000`) so staff (`NV03`–`NV05`) can open today's shift cleanly without hitting `CA_CU_CHUA_GIAO` or `caKhacDangMo`.
  - `doanh_thu = tien_mat_thu + chuyen_khoan_thu`, `tien_mat_he_thong = tien_dau_ca + tien_mat_thu`.

## 5. Post-Change Integrity Verification

Always run a quick check after mutating data:

```powershell
sqlcmd -S localhost,1433 -d shop_cau_long_footstyle -U sa -P 223600 -C -Q "SELECT 'hd_tien_lech' AS chk, COUNT(*) AS err FROM hoa_don WHERE thanh_tien <> tong_tien - ISNULL(so_tien_giam,0) + ISNULL(phi_van_chuyen,0) UNION ALL SELECT 'gc_dang_mo', COUNT(*) FROM giao_ca WHERE trang_thai = 1 UNION ALL SELECT 'spct_het_hang', COUNT(*) FROM san_pham_chi_tiet WHERE so_luong_ton <= 0;"
```
