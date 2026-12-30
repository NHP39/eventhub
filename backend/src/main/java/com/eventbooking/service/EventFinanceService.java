package com.eventbooking.service;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.EventSettlement;
import com.eventbooking.entity.EventSettlement.Status;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.PaymentStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventCancellationRequestRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.EventSettlementRepository;
import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.math.BigDecimal.ZERO;

@Service
@RequiredArgsConstructor
public class EventFinanceService {
    public static final String NOTICE = "Quyết toán trong môi trường thử nghiệm";
    private static final String CHANGED = "Bảng kê, số phải trả hoặc ban tổ chức đã thay đổi";
    private final EventRepository events;
    private final BookingRepository bookings;
    private final EventCancellationRequestRepository cancellations;
    private final EventSettlementRepository settlements;
    private final SecurityUtils security;
    private final ObjectMapper json;

    public enum Action { APPROVE, REJECT, PAY }
    public record Line(Long bookingId, String bookingCode, int tickets, String transactionId, LocalDateTime paidAt,
                       BigDecimal gross, BigDecimal ticketAmount, BigDecimal fees, BigDecimal rate,
                       BigDecimal commission, BigDecimal organizer, String state, boolean needsReview) {
        boolean refundable() { return PaymentStatus.REFUND_PENDING.name().equals(state); }
        boolean refunded() { return PaymentStatus.REFUNDED.name().equals(state); }
        boolean credited() { return organizer != null && !refunded() && !needsReview; }
    }
    public record Change(Long actorId, LocalDateTime at, Status from, Status to, BigDecimal amount,
                         String reason, String reference) {}
    public record Request(Long id, String code, Long eventId, Long managerId, String previousCode, Status status,
                          BigDecimal amount, String note, String receipt, LocalDateTime createdAt, LocalDateTime paidAt,
                          List<Line> statement, List<Change> history, String notice) {}
    public record RequestItem(Long id, String code, Long eventId, String eventTitle, Long managerId, Status status,
                              BigDecimal amount, String receipt, LocalDateTime createdAt) {}
    public record Totals(BigDecimal gross, BigDecimal refunds, BigDecimal tickets, BigDecimal fees,
                         BigDecimal commission, BigDecimal platform, BigDecimal organizer, BigDecimal outstanding,
                         BigDecimal eligible, BigDecimal paid, BigDecimal recovery, BigDecimal unmatched) {
        static Totals zero() { return new Totals(ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO); }
        Totals plus(Totals o) {
            return new Totals(gross.add(o.gross), refunds.add(o.refunds), tickets.add(o.tickets), fees.add(o.fees),
                    commission.add(o.commission), platform.add(o.platform), organizer.add(o.organizer),
                    outstanding.add(o.outstanding), eligible.add(o.eligible), paid.add(o.paid),
                    recovery.add(o.recovery), unmatched.add(o.unmatched));
        }
    }
    public record EventItem(Long eventId, String title, Long managerId, String manager, LocalDateTime endsAt,
                            String eventStatus, Totals totals, String blockReason) {}
    public record Overview(Totals totals, List<EventItem> events, List<RequestItem> requests, String notice) {}
    public record Detail(EventItem event, List<Line> orders, List<Request> history, String notice) {}
    public record ActionResult(Request request, String message) {}
    private record Ledger(List<Line> orders, List<EventSettlement> history, boolean cancellation) {
        EventSettlement active() {
            return history.stream().filter(s -> s.getStatus() == Status.PENDING || s.getStatus() == Status.APPROVED)
                    .findFirst().orElse(null);
        }
        EventSettlement paid() {
            return history.stream().filter(s -> s.getStatus() == Status.PAID).findFirst().orElse(null);
        }
        List<Line> statement() {
            return orders.stream().filter(Line::credited).map(line -> new Line(line.bookingId, line.bookingCode,
                    line.tickets, line.transactionId, line.paidAt, line.gross, line.ticketAmount, line.fees, line.rate,
                    line.commission, line.organizer, PaymentStatus.SUCCESS.name(), false)).toList();
        }
    }

    @Transactional(readOnly = true)
    public Overview overview(Long eventId, Long managerId, LocalDate from, LocalDate to, Status status, String code) {
        boolean admin = security.isCurrentUserAdmin();
        if (!admin) managerId = requireManager();
        if (from != null && to != null && from.isAfter(to)) throw new BadRequestException("Khoảng ngày không hợp lệ");
        List<Event> selected = events.findForFinance(managerId, eventId);
        if (selected.isEmpty()) return new Overview(Totals.zero(), List.of(), List.of(), NOTICE);
        var ids = selected.stream().map(Event::getId).toList();
        var orders = bookings.findFinancialBookings(ids).stream().collect(Collectors.groupingBy(b -> b.getEvent().getId()));
        var history = settlements.findByEventIdInOrderByIdDesc(ids).stream().collect(Collectors.groupingBy(EventSettlement::getEventId));
        var blocked = new HashSet<>(cancellations.findFinanceBlockedEvents(ids));
        var result = new ArrayList<EventItem>();
        var requests = new ArrayList<RequestItem>();
        Totals totals = Totals.zero();
        for (Event event : selected) {
            Ledger ledger = new Ledger(toLines(orders.getOrDefault(event.getId(), List.of())),
                    history.getOrDefault(event.getId(), List.of()), blocked.contains(event.getId()));
            EventItem item = summarize(event, ledger, from, to);
            if ((from != null || to != null) && ledger.orders.stream().noneMatch(line -> inPeriod(line.paidAt, from, to))) continue;
            totals = totals.plus(item.totals);
            result.add(item);
            for (EventSettlement s : ledger.history) {
                if (!admin && !Objects.equals(s.getManagerId(), security.getCurrentUserId())) continue;
                Status visibleStatus = effectiveStatus(event, ledger, s);
                if (status != null && visibleStatus != status) continue;
                if (code != null && !code.isBlank() && !code(s.getId()).contains(code.strip().toUpperCase(Locale.ROOT))
                        && (s.getReceipt() == null || !s.getReceipt().contains(code.strip().toUpperCase(Locale.ROOT)))) continue;
                requests.add(new RequestItem(s.getId(), code(s.getId()), event.getId(), event.getTitle(),
                        s.getManagerId(), visibleStatus, s.getAmount(), s.getReceipt(), s.getCreatedAt()));
            }
        }
        requests.sort(Comparator.comparing(RequestItem::id).reversed());
        return new Overview(totals, List.copyOf(result), List.copyOf(requests), NOTICE);
    }

    @Transactional(readOnly = true)
    public Detail detail(Long eventId) {
        Event event = readEvent(eventId);
        checkEventAccess(event);
        Ledger ledger = ledger(eventId);
        return new Detail(summarize(event, ledger, null, null), ledger.orders, ledger.history.stream()
                .filter(s -> security.isCurrentUserAdmin() || Objects.equals(s.getManagerId(), security.getCurrentUserId()))
                .map(s -> view(s, effectiveStatus(event, ledger, s))).toList(), NOTICE);
    }

    @Transactional(readOnly = true)
    public Request getRequest(Long id) {
        Long eventId = settlements.findEventId(id).orElseThrow(() -> new ResourceNotFoundException("Yêu cầu không tồn tại"));
        Event event = readEvent(eventId);
        EventSettlement existing = findRequest(id);
        checkEventAccess(event);
        if (!security.isCurrentUserAdmin() && !Objects.equals(existing.getManagerId(), requireManager())) {
            throw new AccessDeniedException("Yêu cầu thuộc ban tổ chức khác");
        }
        return view(existing, effectiveStatus(event, ledger(eventId), existing));
    }

    @Transactional
    public ActionResult submit(Long eventId, String note) {
        Long actor = requireManager();
        Event event = lockEvent(eventId);
        checkEventAccess(event);
        if (!Objects.equals(managerId(event), actor)) throw new AccessDeniedException("Sự kiện thuộc ban tổ chức khác");
        Ledger ledger = ledger(eventId);
        invalidate(event, ledger);
        if (ledger.active() != null) return result(ledger.active(), null);
        String reason = blockReason(event, ledger);
        if (reason != null) return result(null, reason);
        var request = new EventSettlement();
        request.setEventId(eventId);
        request.setManagerId(actor);
        if (!ledger.history.isEmpty()) request.setPreviousId(ledger.history.getFirst().getId());
        request.setCreatedAt(EventRules.now());
        request.setAmount(organizer(ledger.statement()));
        request.setStatement(write(ledger.statement()));
        request.setNote(clean(note));
        append(request, Status.PENDING, actor, null, null);
        return result(settlements.save(request), null);
    }

    @Transactional
    public ActionResult act(Long id, Action action, String reason) {
        if (!security.isCurrentUserAdmin()) throw new AccessDeniedException("Chỉ quản trị viên được xét duyệt");
        Long eventId = settlements.findEventId(id).orElseThrow(() -> new ResourceNotFoundException("Yêu cầu không tồn tại"));
        Event event = lockEvent(eventId);
        var request = findRequest(id);
        if (request.getStatus() == Status.PAID && action == Action.PAY) return result(request, null);
        var ledger = ledger(eventId);
        invalidate(event, ledger);
        if (request.getStatus() == Status.STALE) return result(request, CHANGED);
        Long actor = security.getCurrentUserId();
        if (action == Action.REJECT) {
            if (request.getStatus() != Status.PENDING) throw new BadRequestException("Chỉ từ chối yêu cầu đang chờ duyệt");
            String explanation = clean(reason);
            if (explanation == null) throw new BadRequestException("Cần nhập lý do từ chối");
            append(request, Status.REJECTED, actor, explanation, code(id));
            return result(request, null);
        }
        String block = blockReason(event, ledger);
        if (block != null) return result(request, block);
        if (action == Action.APPROVE && request.getStatus() == Status.APPROVED) return result(request, null);
        if (action == Action.APPROVE && request.getStatus() == Status.PENDING) {
            append(request, Status.APPROVED, actor, null, code(id));
            return result(request, null);
        }
        if (action == Action.PAY && request.getStatus() == Status.APPROVED) {
            String receipt = "EH-SIM-" + id;
            request.setReceipt(receipt);
            request.setPaidAt(EventRules.now());
            append(request, Status.PAID, actor, null, receipt);
            return result(request, null);
        }
        throw new BadRequestException("Trạng thái yêu cầu không cho phép thao tác này");
    }

    private Ledger ledger(Long id) {
        var ids = List.of(id);
        return new Ledger(toLines(bookings.findFinancialBookings(ids)), settlements.findByEventIdOrderByIdDesc(id),
                !cancellations.findFinanceBlockedEvents(ids).isEmpty());
    }

    private Event readEvent(Long id) {
        return events.findById(id).orElseThrow(() -> new ResourceNotFoundException("Sự kiện không tồn tại"));
    }

    private Event lockEvent(Long id) {
        return events.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Sự kiện không tồn tại"));
    }

    private EventSettlement findRequest(Long id) {
        return settlements.findById(id).orElseThrow(() -> new ResourceNotFoundException("Yêu cầu không tồn tại"));
    }

    private void checkEventAccess(Event event) {
        if (!security.isCurrentUserAdmin() && !Objects.equals(managerId(event), requireManager())) {
            throw new AccessDeniedException("Sự kiện thuộc ban tổ chức khác");
        }
    }

    private Long requireManager() {
        if (!security.isCurrentUserManager() || security.getCurrentUserId() == null) {
            throw new AccessDeniedException("Chức năng dành cho ban tổ chức");
        }
        return security.getCurrentUserId();
    }

    private static Long managerId(Event event) { return event.getManager() == null ? null : event.getManager().getId(); }
    private static String code(Long id) { return "QT-" + id; }

    private static String clean(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.strip().length() > 1000) throw new BadRequestException("Nội dung tối đa 1.000 ký tự");
        return value.strip();
    }

    private void invalidate(Event event, Ledger ledger) {
        EventSettlement active = ledger.active();
        if (active != null && effectiveStatus(event, ledger, active) == Status.STALE) {
            append(active, Status.STALE, security.getCurrentUserId(), CHANGED, code(active.getId()));
        }
    }

    private Status effectiveStatus(Event event, Ledger ledger, EventSettlement s) {
        if (s != ledger.active()) return s.getStatus();
        if (!Objects.equals(managerId(event), s.getManagerId()) || !s.getStatement().equals(write(ledger.statement()))) return Status.STALE;
        return s.getStatus();
    }

    private static String blockReason(Event event, Ledger ledger) {
        if (ledger.paid() != null) return "Sự kiện đã quyết toán";
        if (event.getManager() == null) return "Sự kiện chưa có ban tổ chức phụ trách";
        if (event.getStatus() == EventStatus.CANCELLED) return "Sự kiện đã hủy";
        if (event.getStatus() == EventStatus.DRAFT || event.getStatus() == EventStatus.PENDING_REVIEW) return "Sự kiện chưa công bố";
        if (event.getEndTime() == null || EventRules.now().isBefore(event.getEndTime())) return "Sự kiện chưa kết thúc";
        if (ledger.cancellation) return "Đang xử lý yêu cầu hủy hoặc hoàn tiền";
        if (ledger.orders.stream().anyMatch(Line::refundable)) return "Còn giao dịch đang chờ hoàn tiền";
        if (ledger.orders.stream().anyMatch(Line::needsReview)) return "Cần kiểm tra thông tin giao dịch trước khi quyết toán";
        if (organizer(ledger.statement()).signum() <= 0) return "Không có số tiền phải trả";
        return null;
    }

    private EventItem summarize(Event event, Ledger ledger, LocalDate from, LocalDate to) {
        var lines = ledger.orders.stream().filter(l -> inPeriod(l.paidAt, from, to)).toList();
        var credited = lines.stream().filter(Line::credited).toList();
        BigDecimal gross = sum(lines, Line::gross);
        BigDecimal refunds = sum(lines.stream().filter(Line::refunded).toList(), Line::gross);
        BigDecimal tickets = sum(credited, Line::ticketAmount);
        BigDecimal fees = sum(credited, Line::fees);
        BigDecimal commission = sum(credited, Line::commission);
        BigDecimal platform = fees.add(commission);
        BigDecimal organizer = organizer(credited);
        var paidRequest = ledger.paid();
        var current = lines.stream().collect(Collectors.toMap(Line::bookingId, Function.identity()));
        var paidLines = paidRequest == null ? List.<Line>of()
                : readStatement(paidRequest).stream().filter(l -> inPeriod(l.paidAt, from, to)).toList();
        BigDecimal paid = organizer(paidLines);
        BigDecimal recovery = organizer(paidLines.stream().filter(l -> {
            Line now = current.get(l.bookingId);
            return now != null && now.refunded();
        }).toList());
        BigDecimal outstanding = organizer.subtract(paid).add(recovery);
        BigDecimal unmatched = gross.subtract(refunds).subtract(platform).subtract(organizer);
        String reason = blockReason(event, ledger);
        BigDecimal eligible = reason == null ? outstanding : ZERO;
        return new EventItem(event.getId(), event.getTitle(), managerId(event),
                event.getManager() == null ? null : event.getManager().getFullName(), event.getEndTime(),
                event.getStatus().name(), new Totals(gross, refunds, tickets, fees, commission, platform, organizer,
                outstanding, eligible, paid, recovery, unmatched), reason);
    }

    private static boolean inPeriod(LocalDateTime date, LocalDate from, LocalDate to) {
        if (from == null && to == null) return true;
        return date != null && (from == null || !date.toLocalDate().isBefore(from))
                && (to == null || !date.toLocalDate().isAfter(to));
    }

    private static BigDecimal sum(List<Line> lines, Function<Line, BigDecimal> amount) {
        return lines.stream().map(amount).filter(Objects::nonNull).reduce(ZERO, BigDecimal::add);
    }

    private static BigDecimal organizer(List<Line> lines) { return sum(lines, Line::organizer); }

    private static List<Line> toLines(List<Booking> source) {
        return source.stream().map(b -> {
            var payment = b.getPayment();
            var status = payment == null ? null : payment.getStatus();
            boolean hasAmounts = b.getTicketAmount() != null && b.getServiceFeeAmount() != null
                    && b.getCommissionRate() != null && b.getCommissionAmount() != null;
            boolean wasConfirmed = b.getStatus() == BookingStatus.CONFIRMED || b.getQrSecretToken() != null;
            boolean refunded = status == PaymentStatus.REFUNDED;
            boolean received = status == PaymentStatus.SUCCESS || status == PaymentStatus.REFUND_PENDING || refunded;
            boolean matched = received && payment.getPaymentDate() != null && payment.getTransactionId() != null
                    && payment.getAmount().compareTo(b.getTotalAmount()) == 0;
            boolean review = !matched || !hasAmounts && !refunded || status == PaymentStatus.SUCCESS && !wasConfirmed;
            BigDecimal gross = received ? payment.getAmount() : ZERO;
            return new Line(b.getId(), b.getBookingCode(), b.getTotalTickets(),
                    payment == null ? null : payment.getTransactionId(), payment == null ? null : payment.getPaymentDate(),
                    gross, b.getTicketAmount(), b.getServiceFeeAmount(), b.getCommissionRate(), b.getCommissionAmount(),
                    hasAmounts && wasConfirmed ? b.getTicketAmount().subtract(b.getCommissionAmount()) : null,
                    status == null ? "MISSING_PAYMENT" : status.name(), review);
        }).toList();
    }

    private void append(EventSettlement request, Status next, Long actor, String reason, String reference) {
        var changes = new ArrayList<>(readHistory(request));
        changes.add(new Change(actor, EventRules.now(), request.getStatus(), next, request.getAmount(), reason, reference));
        request.setHistory(write(changes));
        request.setStatus(next);
    }

    private ActionResult result(EventSettlement s, String message) { return new ActionResult(s == null ? null : view(s), message); }

    private Request view(EventSettlement s) {
        return view(s, s.getStatus());
    }

    private Request view(EventSettlement s, Status visibleStatus) {
        return new Request(s.getId(), code(s.getId()), s.getEventId(), s.getManagerId(),
                s.getPreviousId() == null ? null : code(s.getPreviousId()), visibleStatus, s.getAmount(), s.getNote(),
                s.getReceipt(), s.getCreatedAt(), s.getPaidAt(), readStatement(s), readHistory(s), NOTICE);
    }

    private List<Line> readStatement(EventSettlement s) { return read(s.getStatement(), new TypeReference<>() {}); }
    private List<Change> readHistory(EventSettlement s) {
        return s.getHistory() == null ? List.of() : read(s.getHistory(), new TypeReference<>() {});
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Không ghi được bảng kê", ex); }
    }

    private <T> T read(String value, TypeReference<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Không đọc được bảng kê", ex); }
    }
}
