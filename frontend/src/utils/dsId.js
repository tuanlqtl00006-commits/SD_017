/** Đọc danh sách id trên đường dẫn, vd ?bienThe=3,5,9 -> [3, 5, 9] (bỏ giá trị hỏng và trùng). */
export const docDsId = (v) => [...new Set(String(v ?? '').split(',').map(Number).filter((n) => Number.isInteger(n) && n > 0))]
