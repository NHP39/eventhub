export async function loadTicketQrImages(booking, bookingId, getQrImage, urlObject = URL) {
  if (!booking || booking.status !== 'CONFIRMED') {
    throw new Error('Chỉ có thể tải mã QR cho đơn đã xác nhận');
  }

  const qrTokens = String(booking.qrSecretToken || '')
    .split(',')
    .map(token => token.trim())
    .filter(Boolean);
  if (qrTokens.length === 0) {
    throw new Error('Đơn đặt vé chưa có mã QR');
  }
  if (typeof getQrImage !== 'function') {
    throw new TypeError('Hàm tải ảnh QR không hợp lệ');
  }

  const objectUrls = [];
  try {
    for (let index = 0; index < qrTokens.length; index += 1) {
      const response = await getQrImage(bookingId, index + 1);
      if (!response?.data) {
        throw new Error(`Không nhận được ảnh QR của vé ${index + 1}`);
      }
      objectUrls.push(urlObject.createObjectURL(response.data));
    }
    return objectUrls;
  } catch (error) {
    objectUrls.forEach(objectUrl => urlObject.revokeObjectURL(objectUrl));
    throw error;
  }
}
