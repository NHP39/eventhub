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

    Match recommend(ObjectNode filters, LocalDateTime now) {
        if(filters.path("flexHour").asBoolean() && !filters.path("exactOnly").asBoolean()){
            var relaxed=filters.deepCopy();
            relaxed.remove(List.of("hour","startMinute","endMinute"));
            var all=load(relaxed,List.of(),now);
            var exact=all.stream().filter(c->timeMatches(filters,c.start())).toList();
            if(!exact.isEmpty()) return new Match(exact,"",filters);
            if(!all.isEmpty()) return new Match(all,"đổi khung giờ",relaxed);
        } else return new Match(load(filters,List.of(),now),"",filters);
        return new Match(List.of(),"",filters);
    }

    private static boolean timeMatches(JsonNode p, LocalDateTime start){
        int minute=start.getHour()*60+start.getMinute();
        return minute>=p.path("startMinute").asInt(p.path("hour").asInt()*60)
                && minute<=p.path("endMinute").asInt(1439);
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
        return load(p,id==null?List.of():List.of(id),now).stream().limit(Math.clamp(p.path("resultCount").asInt(3),1,3)).toList();
    }

    List<Card> compare(JsonNode p,List<Conversation.Ref> refs,LocalDateTime now){
        var order=refs.stream().map(Conversation.Ref::id).toList();
        var cards=load(p,order,now);
        cards.sort(Comparator.comparingInt(c->order.indexOf(c.id())));
        return cards;
    }

    private List<Card> load(JsonNode p,List<Long> ids,LocalDateTime now){
        long begin=System.nanoTime();
        try {return query(p,ids,now);}
        finally {ChatMetrics.current().db+=System.nanoTime()-begin;}
    }

    private List<Card> query(JsonNode p,List<Long> selected,LocalDateTime now){
        boolean detail = "detail".equals(p.path("action").asText());
        int qty = p.path("quantity").asInt(1);
        if (qty < 1 || qty > 10000) throw new IllegalArgumentException();
        BigDecimal fee = ChatMetrics.current().fee(config);
        String sql = """
            select e.id,e.category,e.title,e.start_time,e.end_time,e.sale_start_time,e.sale_end_time,e.status,e.short_description,e.description,coalesce(e.thumbnail_url,e.banner_url,e.image_url) as artwork,
                   v.name,v.address,v.city,v.is_active as venue_active
            from events e join venues v on v.id=e.venue_id
            where e.status in ('PUBLISHED','ONGOING','CANCELLED','COMPLETED')
            """;
        Map<String,Object> args = new HashMap<>();
        if (!selected.isEmpty()) {
            sql += " and e.id in (:id)";
            args.put("id",selected);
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
                sql += " and e.end_time>:start";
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
        var ids=rows.stream().map(row->((Number)row.get("id")).longValue()).toList();
        ChatMetrics.current().candidates+=ids.size();
        Map<Long,List<Quote>> tickets=new HashMap<>();
        for(int offset=0;offset<ids.size();offset+=500){
            var batch=ids.subList(offset,Math.min(ids.size(),offset+500));
            db.sql("""
                select t.event_id,t.name,t.price,t.remaining_quantity,t.max_per_booking,t.status,z.is_active as zone_active
                from ticket_categories t join zones z on z.id=t.zone_id
                where t.event_id in (:ids) order by t.event_id,t.price,t.id
                """).param("ids",batch).query((rs,i)->{
                    int left=rs.getInt("remaining_quantity"),limit=rs.getInt("max_per_booking");
                    BigDecimal price=rs.getBigDecimal("price"),count=BigDecimal.valueOf(qty);
                    BigDecimal unitFee=price.signum()==0?BigDecimal.ZERO:fee;
                    String reason=!"AVAILABLE".equals(rs.getString("status")) || !rs.getBoolean("zone_active")
                            ? "Ngừng bán" : left<=0 ? "Hết vé" : left<qty ? "Không đủ vé" :
                            qty>limit ? "Vượt giới hạn "+limit+" vé/đơn" : "";
                    var quote=new Quote(rs.getString("name"),price,unitFee.multiply(count),qty,
                            price.add(unitFee).multiply(count),left,limit,reason);
                    tickets.computeIfAbsent(rs.getLong("event_id"),k->new ArrayList<>()).add(quote);
                    return i;
                }).list();
        }
        List<Card> cards = new ArrayList<>();
        Map<Long,Double> scores=new HashMap<>();
        String city = cityName(p.path("city").asText(""));
        String keyword = ChatController.fold(p.path("keyword").asText(""));
        String activity = p.path("activity").asText("");
        for (var row:rows) {
            long eventId = ((Number)row.get("id")).longValue();
            String title = (String)row.get("title");
            String venue = row.get("name")+", "+Objects.toString(row.get("address"),"")+" "+Objects.toString(row.get("city"),"");
            String location = cityName(Objects.toString(row.get("city"),""));
            String description=publicDescription(row);
            String content=title+" "+description;
            String venueFilter=ChatController.fold(p.path("venue").asText(""));
            if(selected.isEmpty() && ((!city.isEmpty() && !location.equals(city))
                    || !ChatController.fold(venue).contains(venueFilter)
                    || !ChatIntent.matchesActivity(activity,content)
                    || detail && !ChatController.fold(title).contains(keyword))) continue;
            LocalDateTime start = ((java.sql.Timestamp)row.get("start_time")).toLocalDateTime();
            LocalDateTime end = ((java.sql.Timestamp)row.get("end_time")).toLocalDateTime();
            if(!detail && !timeMatches(p,start)) continue;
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
            String tier=ChatController.fold(p.path("tier").asText(""));
            List<Quote> quotes=tickets.getOrDefault(eventId,List.of()).stream()
                    .filter(q->tier.isEmpty() || ChatIntent.matchesActivity(tier,q.name()))
                    .map(q->state.isEmpty()?q:new Quote(q.name(),q.price(),q.fees(),qty,q.total(),q.remaining(),q.limit(),state))
                    .filter(q->detail || q.reason().isEmpty() && withinBudget(q,p)).toList();
            if(!detail && quotes.isEmpty()) continue;
            String searchable=content+" "+venue+" "+row.get("category")+" "+
                    String.join(" ",quotes.stream().map(Quote::name).toList());
            if(!detail && !ChatIntent.matchesActivity(keyword,searchable)) continue;
            var card=new Card(eventId,title,venue,start,end,state,description,
                    (String)row.get("city"),(String)row.get("artwork"),detail?quotes:quotes.subList(0,1));
            cards.add(card);
            if(!detail) scores.put(eventId,score(p,card,searchable));
        }
        if(!detail && p.path("cheapest").asBoolean())
            cards.sort(Comparator.comparing(c->c.quotes().getFirst().total()));
        else if(!detail && !p.path("sort").asText().equals("earliest"))
            cards.sort(Comparator.comparingDouble((Card c)->scores.get(c.id())).reversed());
        return cards;
    }

    // Stable ties retain SQL start_time/id order. Missing signals contribute nothing.
    private static double score(JsonNode p,Card c,String content){
        double score=0;
        for(String key:List.of("activity","keyword")){
            String term=p.path(key).asText("");
            if(!term.isBlank() && ChatIntent.matchesActivity(term,c.title())) score+=4;
        }
        for(String key:List.of("preferences","purpose")){
            String value=p.path(key).asText("");
            if(value.isBlank()) continue;
            var tokens=Arrays.stream(ChatController.fold(value).split("[^a-z0-9]+")).filter(v->v.length()>1).distinct().toList();
            if(!tokens.isEmpty()) score+=3.0*tokens.stream().filter(v->ChatIntent.matchesActivity(v,content)).count()/tokens.size();
        }
        if(p.has("budget") && p.path("budget").asLong()>0 && (p.has("preferences") || p.has("purpose"))){
            var q=c.quotes().getFirst();
            score+=1.5*(1-q.total().doubleValue()/spendingLimit(q,p).doubleValue());
        }
        return score;
    }

    private static String publicDescription(Map<String,Object> row){
        String description=Objects.toString(row.get("description"),"");
        String brief=Objects.toString(row.get("short_description"),"");
        if(!brief.isBlank() && !description.contains(brief)) description=brief+"\n"+description;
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
