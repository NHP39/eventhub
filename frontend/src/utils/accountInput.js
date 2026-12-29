export const passwordHelp = 'Mật khẩu phải có ít nhất 8 ký tự và tối đa 72 byte UTF-8';
export const validPassword = value => [...value].length >= 8 && new TextEncoder().encode(value).length <= 72;
export const validName = value => [...value.trim()].length >= 1 && [...value.trim()].length <= 100;
export const validPhone = value => {
  const phone = value.trim().replace(/[ .-]/g, '').replace(/^\+84/, '0');
  return value.trim() === '' || /^0(?:[35789][0-9]{8}|2[0-9]{9})$/.test(phone);
};
export const validOtp = value => /^[0-9]{6}$/.test(value);
