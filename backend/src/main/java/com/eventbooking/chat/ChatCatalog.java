package com.eventbooking.chat;

import com.eventbooking.service.SystemConfigService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service
record ChatCatalog(JdbcClient db, SystemConfigService config) {
    record Card(long id, String title, String venue, LocalDateTime start, LocalDateTime end,
                String status, String description, String city, String image, List<Quote> quotes) {}
    record Quote(String name, BigDecimal price, BigDecimal fees, int quantity, BigDecimal total,
                 int remaining, int limit, String reason) {}

    record Match(List<Card> cards, String alternative, ObjectNode applied) {}

    // Try one change at a time, keeping party size and spending limit intact.
    Match recommend(ObjectNode filters, LocalDateTime now) {
        var exact=find(filters,null,now);
        if(!exact.isEmpty() || filters.path("exactOnly").asBoolean()) return new Match(exact,"",filters);
        var options=new LinkedHashMap<String,List<String>>();
        options.put("đổi hạng vé", List.of("tier"));
        options.put("đổi khung giờ", List.of("hour","startMinute"));
        options.put("xem ngày khác", List.of("from","to"));
        options.put("xem thể loại khác", List.of("category"));
        options.put("xem các sự kiện khác", List.of("keyword"));
        if(filters.hasNonNull("city") && filters.hasNonNull("keyword")) options.put("xem hoạt động cùng thể loại vào ngày khác",List.of("keyword","from","to","hour","startMinute"));
        if(filters.has("city")) options.put("đổi cả ngày và thể loại", List.of("from","to","hour","startMinute","category","keyword"));
        for(var option:options.entrySet()) {
            boolean hourOnly=option.getValue().contains("hour") && !option.getValue().contains("from");
            if(filters.path("flexHour").asBoolean() && !hourOnly) continue;
            if(!(hourOnly && filters.path("flexHour").asBoolean()) && filters.path("fixedDate").asBoolean() && option.getValue().stream().anyMatch(Set.of("from","to","hour")::contains)) continue;
            if(filters.path("fixedCategory").asBoolean() && option.getValue().contains("category")) continue;
            if(option.getValue().stream().noneMatch(filters::hasNonNull)) continue;
            var relaxed=filters.deepCopy();
            relaxed.remove(option.getValue());
            var results=find(relaxed,null,now);
            if(!results.isEmpty()) return new Match(results,option.getKey(),relaxed);
        }
        return new Match(List.of(),"",filters);
    }

    static String cityName(String city) {
        String normalized=ChatController.fold(city).replaceFirst("^(thanh pho|tp) *","").trim();
        return switch(normalized){
            case "hcm","sg","sai gon" -> "ho chi minh";
            case "hn" -> "ha noi";
            default -> normalized;
        };
    }

    List<Card> find(JsonNode p, Long id, LocalDateTime now) {
        boolean detail = "detail".equals(p.path("action").asText());
        int resultLimit=detail?3:Math.clamp(p.path("resultCount").asInt(3),1,3);
        int qty = p.path("quantity").asInt(1);
        if (qty < 1 || qty > 10000) throw new IllegalArgumentException();
        BigDecimal fee = new BigDecimal(config.getConfigValue("SERVICE_FEE","0"));
        String sql = """
            select e.id,e.title,e.start_time,e.end_time,e.sale_start_time,e.sale_end_time,e.status,e.short_description,e.description,coalesce(e.thumbnail_url,e.banner_url,e.image_url) as artwork,
                   v.name,v.address,v.city,v.is_active as venue_active
            from events e join venues v on v.id=e.venue_id
            where e.status in ('PUBLISHED','ONGOING','CANCELLED','COMPLETED')
            """;
        Map<String,Object> args = new HashMap<>();
        if (id != null) {
            sql += " and e.id=:id";
            args.put("id",id);
        } else {
            if (!detail) {
                sql += " and e.status='PUBLISHED' and v.is_active=true and e.start_time>:now and e.sale_start_time<=:now and e.sale_end_time>:now";
                args.put("now",now);
            }
            if (p.hasNonNull("category")) {
                sql += " and e.category=:category";
                args.put("category",p.path("category").asText());
            }
            if (p.hasNonNull("from")) {
                sql += " and e.end_time>=:start";
                args.put("start",LocalDate.parse(p.path("from").asText()).atStartOfDay());
            }
            if (p.hasNonNull("to")) {
                sql += " and e.start_time<:end";
                args.put("end",LocalDate.parse(p.path("to").asText()).plusDays(1).atStartOfDay());
            }
            if (p.hasNonNull("hour")) {
                sql += " and extract(hour from e.start_time)>=:hour";
                args.put("hour",p.path("hour").asInt());
            }
        }
        var rows = db.sql(sql+" order by e.start_time,e.id").params(args).query().listOfRows();
        List<Card> cards = new ArrayList<>();
        String city = cityName(p.path("city").asText(""));
        String keyword = ChatController.fold(p.path("keyword").asText(""));
        String activity = p.path("activity").asText("");
        for (var row:rows) {
            long eventId = ((Number)row.get("id")).longValue();
            String title = (String)row.get("title");
            String venue = row.get("name")+", "+Objects.toString(row.get("address"),"")+" "+Objects.toString(row.get("city"),"");
            String location = cityName(Objects.toString(row.get("city"),""));
            String normalizedTitle = ChatController.fold(title);
            if (id==null && (!normalizedTitle.contains(keyword) || !location.contains(city)
                    || !ChatIntent.matchesActivity(activity, normalizedTitle))) continue;
            LocalDateTime start = ((java.sql.Timestamp)row.get("start_time")).toLocalDateTime();
            LocalDateTime end = ((java.sql.Timestamp)row.get("end_time")).toLocalDateTime();
            if(!detail && p.has("startMinute") && start.getHour()*60+start.getMinute()<p.path("startMinute").asInt()) continue;
            String status = (String)row.get("status");
            var saleStart = (java.sql.Timestamp) row.get("sale_start_time");
            var saleEnd = (java.sql.Timestamp) row.get("sale_end_time");
            String state = status.equals("CANCELLED") ? "Đã hủy" :
                    status.equals("COMPLETED") || !end.isAfter(now) ? "Đã kết thúc" :
                    !start.isAfter(now) || status.equals("ONGOING") ? "Sự kiện đã bắt đầu và ngừng bán" :
                    !Boolean.TRUE.equals(row.get("venue_active")) || saleStart == null || saleEnd == null ? "Ngừng bán" :
                    now.isBefore(saleStart.toLocalDateTime()) ? "Chưa mở bán" :
                    !now.isBefore(saleEnd.toLocalDateTime()) ? "Đã đóng bán" : "";
            if (!detail && !state.isEmpty()) continue;
            List<Quote> quotes = db.sql("""
                    select t.name,t.price,t.remaining_quantity,t.max_per_booking,t.status,z.is_active as zone_active
                    from ticket_categories t join zones z on z.id=t.zone_id
                    where t.event_id=? order by t.price,t.id
                    """).param(eventId).query((rs,i)->{
                int left = rs.getInt("remaining_quantity"), limit = rs.getInt("max_per_booking");
                BigDecimal price = rs.getBigDecimal("price");
                BigDecimal count = BigDecimal.valueOf(qty);
                BigDecimal unitFee = price.signum() == 0 ? BigDecimal.ZERO : fee;
                String reason = !state.isEmpty() ? state : !rs.getString("status").equals("AVAILABLE") || !rs.getBoolean("zone_active")
                        ? "Ngừng bán" : left==0 ? "Hết vé" : left<qty ? "Không đủ vé" :
                        qty>limit ? "Vượt giới hạn "+limit+" vé/đơn" : "";
                return new Quote(rs.getString("name"),price,unitFee.multiply(count),qty,
                        price.add(unitFee).multiply(count),left,limit,reason);
            }).list().stream().filter(q->ChatController.fold(q.name()).contains(ChatController.fold(p.path("tier").asText(""))))
              .filter(q->detail || q.reason().isEmpty()).filter(q->withinBudget(q,p)).toList();
            if (!detail && quotes.isEmpty()) continue;
            cards.add(new Card(eventId,title,venue,start,end,state,publicDescription(row),
                    (String)row.get("city"),(String)row.get("artwork"),detail?quotes:quotes.subList(0,1)));
            if (cards.size()==resultLimit && (detail || !p.path("cheapest").asBoolean())) break;
        }
        if (!detail && p.path("cheapest").asBoolean())
            cards.sort(Comparator.comparing(c->c.quotes().getFirst().total()));
        return cards.stream().limit(resultLimit).toList();
    }

    private static String publicDescription(Map<String,Object> row){
        String description=Objects.toString(row.get("description"),"");
        if(description.isBlank()) description=Objects.toString(row.get("short_description"),"");
        return description.replaceAll("(?s)<[^>]+>"," ").replaceAll("https?://\\S+","")
                .replaceAll("(?i)thông tin sự kiện:\\s*$","").strip();
    }

    static BigDecimal spendingLimit(Quote q, JsonNode p) {
        return BigDecimal.valueOf(p.path("budget").asLong())
                .multiply(BigDecimal.valueOf(p.path("perTicket").asBoolean()?q.quantity():1));
    }

    static boolean withinBudget(Quote q, JsonNode p) {
        if (!p.hasNonNull("budget")) return true;
        int comparison = q.total().compareTo(spendingLimit(q,p));
        return comparison < 0 || comparison == 0 && !p.path("strict").asBoolean();
    }
}
