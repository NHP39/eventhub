import { formatCurrency } from '../../utils/helpers';

const FIELDS = [
  ['gross', 'Khách đã trả'], ['refunds', 'Đã hoàn'], ['tickets', 'Tiền vé ròng'],
  ['fees', 'Phí dịch vụ ròng'], ['commission', 'Hoa hồng ròng'], ['platform', 'Phần EventHub'],
  ['organizer', 'Phần ban tổ chức'], ['outstanding', 'Còn phải trả'], ['eligible', 'Đủ điều kiện'],
  ['paid', 'Đã chi mô phỏng'], ['recovery', 'Cần thu hồi'], ['unmatched', 'Chờ đối soát'],
];

export default function FinanceTotals({ totals }) {
  return (
    <dl className="finance-totals">
      {FIELDS.map(([key, label]) => (
        <div key={key} className="card">
          <dt>{label}</dt><dd>{formatCurrency(totals[key])}</dd>
        </div>
      ))}
    </dl>
  );
}
