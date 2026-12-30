import { formatCurrency } from '../../utils/helpers';

export default function FinanceTotals({ totals, compact = false, processing = 0 }) {
  const fields = [
    ['Doanh thu ban tổ chức', totals.organizer, 'Tiền vé sau khi trừ hoa hồng'],
    ['Chưa quyết toán', totals.outstanding, 'Bao gồm cả sự kiện chưa kết thúc'],
    ['Đã quyết toán', totals.paid, 'Đã có biên nhận'],
  ];
  if (processing > 0) fields.splice(2, 0, ['Đang xử lý', processing, 'Trong số tiền chưa quyết toán']);
  if (!compact) fields.unshift(['Doanh thu EventHub', totals.platform, 'Phí dịch vụ và hoa hồng']);
  return <>
    <dl className="finance-totals">
      {fields.map(([label, amount, description]) => (
        <div key={label} className="card">
          <dt>{label}</dt>
          <dd>{formatCurrency(amount)}<small>{description}</small></dd>
        </div>
      ))}
    </dl>
    {Number(totals.unmatched) > 0 && <p role="status" className="finance-warning">
      {formatCurrency(totals.unmatched)} chưa được tính vào doanh thu vì thông tin giao dịch thiếu hoặc chưa khớp.
    </p>}
    {Number(totals.recovery) > 0 && <p role="status" className="finance-warning">
      Khách đã được hoàn tiền sau khi quyết toán. Khoản ban tổ chức đã nhận tương ứng là {formatCurrency(totals.recovery)}.
      {' '}Quản trị viên cần kiểm tra khoản này trước khi điều chỉnh.
    </p>}
  </>;
}
