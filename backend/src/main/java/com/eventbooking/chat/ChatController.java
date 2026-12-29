package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatCatalog catalog;
    private final GeminiPlanner planner;
    private final SecurityUtils security;
    private final Map<String,Session> sessions = new LinkedHashMap<>();
    private final Map<String,Integer> hits = new HashMap<>();
    private long minute;
    record Session(Long owner, long expires, Conversation memory) {}
    record Request(String message,String conversationId,Long eventId) {}
    record Reply(String answer,String mode,String conversationId,List<ChatCatalog.Card> cards, List<String> suggestions) {
        Reply(String answer,String mode,String sid,List<ChatCatalog.Card> cards){this(answer,mode,sid,cards,List.of());}
    }

    public ChatController(ChatCatalog catalog,GeminiPlanner planner,SecurityUtils security) {
        this.catalog=catalog;
        this.planner=planner;
        this.security=security;
    }
    private static final Map<String,String> HELP = Map.ofEntries(
        Map.entry("book","Đăng nhập → mở sự kiện → Mua vé ngay → chọn ngày nếu cần → mở hạng vé và nhấn + → Đặt vé ngay. Kiểm tra tổng tiền ở trang đơn trước khi thanh toán."),
        Map.entry("invalidDate","Ngày này không hợp lệ. Bạn nhập lại theo dạng ngày/tháng/năm nhé."),
        Map.entry("clarifySearch","Mình chưa xác định được yêu cầu mới. Bạn cho mình biết loại sự kiện, thành phố và ngày muốn đi nhé."),
        Map.entry("fees","Giá niêm yết là tiền vé. EventHub tính thêm phí dịch vụ cho mỗi vé trả phí. Vé miễn phí có tổng tiền 0đ. Bạn mở sự kiện hoặc cho mình biết tên để mình tra tổng tiền nhé."),
        Map.entry("charged","Bạn đừng thanh toán lại ngay để tránh trả tiền hai lần. Hãy kiểm tra trạng thái trong Vé của tôi và lịch sử giao dịch ZaloPay. Nếu tiền đã bị trừ mà đơn vẫn chờ thanh toán, hãy giữ biên nhận để liên hệ hỗ trợ. Đừng gửi mã giao dịch vào chat."),
        Map.entry("pay","Mở Vé của tôi → chọn đơn chờ thanh toán → Thanh toán để đến ZaloPay. Nếu đã bị trừ tiền, kiểm tra lại trạng thái đơn trước khi thử lại."),
        Map.entry("cancel","Vào Vé của tôi → chọn đơn chờ thanh toán → Hủy đơn. Với sự kiện bị hủy, hãy kiểm tra email thông báo. Mình chưa thể xác nhận lúc tiền về tài khoản."),
        Map.entry("qr","Đăng nhập bằng tài khoản đã đặt vé, rồi vào Vé của tôi → mở đơn đã xác nhận → Vé điện tử → In / Lưu PDF. Không chia sẻ mã QR của bạn."),
        Map.entry("favorite","Đăng nhập, mở sự kiện rồi nhấn biểu tượng trái tim. Bạn có thể xem lại trong mục Yêu thích."),
        Map.entry("password","Chọn Quên mật khẩu trên trang đăng nhập và làm theo hướng dẫn qua email. Đừng gửi mã xác minh vào chat."),
        Map.entry("register","Chọn Đăng nhập → Đăng ký ngay, điền thông tin và xác minh email theo hướng dẫn."),
        Map.entry("order","Bạn có thể kiểm tra trạng thái từng đơn trong Vé của tôi. Chat không hiển thị thông tin giao dịch."),
        Map.entry("clarify","Ngân sách bạn muốn tính cho cả nhóm hay cho mỗi vé?"),
        Map.entry("help","Mình có thể tìm sự kiện, tra giá và hướng dẫn mua vé. Bạn thử hỏi “Cuối tuần này ở TP.HCM có gì?” hoặc “Cách đặt vé?” nhé.")
    );
    static String fold(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replace('đ','d').replace("."," ").trim();
    }
    static ObjectNode local(String s,boolean page,LocalDate today) {
        String t=fold(s);
        var p=JsonNodeFactory.instance.objectNode();
        String action=t.contains("huy")||t.contains("hoan tien")?"cancel":
                t.contains("mat khau")?"password":t.contains("dang ky")?"register":
                t.contains("yeu thich")?"favorite":t.matches(".*(qr|in ve|pdf|tai ve|ve cua toi).*")?"qr":
                t.contains("thanh toan")||t.contains("zalopay")?"pay":
                t.matches(".*(cach dat|huong dan|dat ve|mua ve nhu).*")?"book":
                page?"detail":t.matches(".*(su kien|show|nhac|cuoi tuan|concert|workshop|tim |goi y|the thao|ngay mai).*")?"search":"help";
        p.put("action",action);
        if(t.contains("ha noi") || t.matches(".*\\bhn\\b.*")) p.put("city","ha noi");
        if(t.matches(".*(hcm|sai gon|ho chi minh|\\bsg\\b).*")) p.put("city","ho chi minh");
        if(t.contains("da nang")) p.put("city","da nang");
        if(t.matches(".*\\b(nhac|concert)\\b.*")) p.put("category","CONCERT");
        if(t.contains("workshop")) p.put("category","WORKSHOP");
        if(t.contains("the thao")) p.put("category","SPORTS");
        if(t.contains("vip")) p.put("tier","VIP");
        var qty=Pattern.compile("(\\d{1,4})\\s*(ve|nguoi|dua|khach|ban)\\b").matcher(t);
        if(qty.find()) p.put("quantity",Integer.parseInt(qty.group(1)));
        else {
            var words=Pattern.compile("\\b(mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi) (nguoi|ve|dua|khach|ban)\\b").matcher(t);
            if(words.find()) p.put("quantity",1+List.of("mot","hai","ba","bon","nam","sau","bay","tam","chin","muoi").indexOf(words.group(1)));
        }
        if(t.matches(".*(di mot minh|di 1 minh|chi minh minh).*")) p.put("quantity",1);
        else if(!p.has("quantity") && t.matches(".*(minh (voi|va|cung) (nguoi yeu|ban gai|ban trai)|hai vo chong|ca hai dua).*")) p.put("quantity",2);
        if(t.matches(".*(hai|2) vo chong (va |voi |cung )?(mot|1) (be|con).*")) p.put("quantity",3);
        String activity=ChatIntent.activity(t);
        if(!activity.isEmpty()) p.put("activity",activity).put("category","WORKSHOP");
        ChatIntent.parseBudget(p,s);
        if(t.contains("cuoi tuan")){
            LocalDate sun=today.plusDays(7-today.getDayOfWeek().getValue());
            p.put("from",sun.minusDays(1).toString()).put("to",sun.toString());
        } else if(t.contains("ngay mai")||t.contains("hom nay")){
            var day=today.plusDays(t.contains("ngay mai")?1:0).toString();
            p.put("from",day).put("to",day);
        }
        ChatIntent.parseLocal(p,t,today);
        ChatIntent.schedule(p,t,today);
        return p;
    }

    @PostMapping("/messages")
    public Reply chat(@RequestBody Request req,HttpServletRequest http) {
        String msg=Objects.toString(req.message(),"").trim();
        String sid=Objects.toString(req.conversationId(),"");
        Long owner=security.getCurrentUserId();
        long time=System.currentTimeMillis();
        Session previous;
        synchronized(this) {
            if(minute!=time/60000){hits.clear();minute=time/60000;}
            if(hits.size()>5000||hits.merge(http.getRemoteAddr(),1,Integer::sum)>15)
                return new Reply("Bạn nhắn hơi nhanh. Thử lại sau một phút nhé.","local",sid,List.of());
            sessions.values().removeIf(s->s.expires()<time);
            previous=sessions.get(sid);
            if(previous==null||!Objects.equals(previous.owner(),owner)){
                previous=new Session(owner,0,Conversation.empty());
                sid=UUID.randomUUID().toString();
            }
        }
        if(msg.isBlank()||msg.length()>1000||fold(msg).matches("(?s).*(\\b(otp|bearer|password)\\s*[:= ]+\\S+|mat khau\\s*(la|:|=)|@|\\d{8,}|bk-[a-z0-9]+).*"))
            return new Reply("Hãy gửi câu hỏi ngắn, bỏ thông tin cá nhân, mật khẩu, OTP và mã đơn nhé.","local",sid,List.of());
        var now=LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        if(msg.equals("Bắt đầu lại")) return new Reply("Mình đã bỏ các điều kiện cũ. Bạn muốn tìm sự kiện ở đâu?", "eventhub",UUID.randomUUID().toString(),List.of());
        var memory=previous.memory();
        var basic=memory.fallback(msg,req.eventId()!=null,now.toLocalDate());
        JsonNode plan=memory.direct(msg,req.eventId(),now.toLocalDate());
        boolean direct=plan!=null;
        if(!direct) plan=planner.plan(msg,now.toLocalDate(),req.eventId()!=null,memory.context());
        boolean ai=!direct && plan!=null;
        String mode=direct?"eventhub":ai?"gemini":"local";
        if(plan==null) plan=basic;
        String text=fold(msg);
        if(ChatIntent.shift(text) && basic.has("city") && basic.has("category") && !ai) plan=basic;
        if(basic.has("category") && basic.has("city") && text.matches(".*(doi y|chi muon|tim |dung goi y).*")){
            ObjectNode fresh=plan.deepCopy();
            fresh.put("action","search").remove("choice");
            for(String field:List.of("city","category","from","to","quantity","budget","strict","perTicket"))
                if(basic.hasNonNull(field)) fresh.set(field,basic.get(field));
            if(ChatIntent.shift(text)) fresh.put("followUp",false);
            plan=fresh;
        }
        if("search".equals(plan.path("action").asText()) && basic.has("fixedDate")){
            ObjectNode dated=plan.deepCopy();
            dated.set("from",basic.get("from"));
            dated.set("to",basic.get("to"));
            plan=dated;
        }
        var p=memory.resolve(plan,msg,now.toLocalDate());
        if(!direct && basic.has("quantity")) p.set("quantity",basic.get("quantity"));
        if(basic.has("budget") && !ChatIntent.fee(text)){
            for(String field:List.of("budget","strict","perTicket")) p.set(field,basic.get(field));
        }
        if("search".equals(p.path("action").asText())){
            if(basic.has("keyword")) p.set("keyword",basic.get("keyword"));
            ChatIntent.schedule(p,text,now.toLocalDate());
        }
        if(p.path("quantity").asInt(1)<1) return new Reply("Bạn muốn tính lại cho bao nhiêu người? Mỗi lần cần ít nhất một vé.",mode,sid,List.of());
        String action=p.path("action").asText();
        if(action.equals("chooseEvent")){
            var choices=java.util.stream.IntStream.rangeClosed(1,memory.shown().size())
                    .mapToObj(i->"Số "+i+" — "+msg).toList();
            return new Reply("Bạn đang hỏi về suất nào?",mode,sid,List.of(),choices);
        }
        if(action.equals("social")){
            String reply=GeminiPlanner.safeText(plan);
            if(reply.isBlank()) reply=fold(msg).contains("cam on")?"Rất vui vì giúp được bạn! Chúc bạn đi chơi vui nhé.":
                    "Chào bạn! Bạn đang muốn đi đâu hay cần mình giúp chọn vé?";
            return new Reply(reply,mode,sid,List.of());
        }
        if(HELP.containsKey(action)){
            if(action.equals("clarify")) save(sid,owner,memory.next(msg,p,List.of(),req.eventId()));
            return new Reply(HELP.get(action),mode,sid,List.of(),action.equals("clarify")?
                    List.of("Cả nhóm","Mỗi người"):List.of());
        }
        try {
            List<ChatCatalog.Card> cards;
            String alternative="";
            boolean detail=action.equals("detail");
            if(detail){
                int choice=plan.path("choice").asInt();
                if(choice>memory.shown().size() && !memory.shown().isEmpty())
                    return chooseEvent("Danh sách vừa rồi có "+memory.shown().size()+" lựa chọn. Bạn muốn xem mục nào?",mode,sid,memory);
                Long id=memory.target(plan,req.eventId());
                if(id==null && (plan.path("choice").asInt()!=0 || p.path("keyword").asText("").isBlank()))
                    return new Reply("Bạn muốn xem sự kiện nào? Bạn có thể nói tên hoặc số thứ tự trong danh sách vừa rồi.",mode,sid,List.of());
                var query=p.deepCopy();
                query.remove(List.of("budget","from","to","hour"));
                cards=catalog.find(query,id,now);
                if(p.hasNonNull("tier") && cards.stream().noneMatch(c->c.quotes().stream().anyMatch(q->q.reason().isEmpty()))){
                    query.remove("tier");
                    var others=catalog.find(query,id,now);
                    if(others.stream().anyMatch(c->c.quotes().stream().anyMatch(q->q.reason().isEmpty() && ChatCatalog.withinBudget(q,p)))){
                        cards=others;
                        alternative="xem các hạng vé khác của sự kiện";
                    }
                }
            } else if(action.equals("compare") && plan.hasNonNull("compareActivity")){
                var original=memory.filters().deepCopy().put("action","search").put("cheapest",true).put("resultCount",1);
                original.set("quantity",p.get("quantity"));
                original.remove(List.of("budget","strict","perTicket","tier"));
                var other=p.deepCopy().put("action","search").put("cheapest",true).put("resultCount",1)
                        .put("activity",plan.path("compareActivity").asText()).put("category","WORKSHOP");
                other.remove(List.of("budget","strict","perTicket","tier","keyword"));
                for(String field:List.of("from","to","hour","startMinute"))
                    if(!plan.hasNonNull(field)) other.remove(field);
                Long focused=memory.focus()==null?null:memory.focus().id();
                List<ChatCatalog.Card> base=focused==null?catalog.find(original,null,now):
                        catalog.find(original.put("action","detail"),focused,now);
                List<ChatCatalog.Card> target=catalog.find(other,null,now);
                if(base.isEmpty() || target.isEmpty())
                    return new Reply("Mình chưa tìm được vé cho cả hai hoạt động để so sánh"+place(p)+".",mode,sid,List.of());
                cards=List.of(base.getFirst(),target.getFirst());
            } else if(action.equals("compare")){
                if(memory.shown().size()<2)
                    return new Reply("Bạn muốn so sánh hai sự kiện nào? Hãy cho mình biết tên hoặc tìm một nhóm sự kiện trước nhé.",mode,sid,List.of());
                if(ChatIntent.refs(text).stream().anyMatch(i->i>memory.shown().size()))
                    return new Reply("Danh sách vừa rồi chỉ có "+memory.shown().size()+" lựa chọn. Bạn muốn so sánh mục nào?",mode,sid,List.of());
                var query=p.deepCopy().put("action","detail");
                query.remove(List.of("budget","tier","from","to"));
                cards=memory.shown().stream().flatMap(ref->catalog.find(query,ref.id(),now).stream()).toList();
                if(cards.size()!=memory.shown().size()) return new Reply("Danh sách sự kiện vừa thay đổi. Bạn tìm lại trước khi so sánh nhé.",mode,sid,List.of());
            } else {
                var match=catalog.recommend(p,now);
                cards=match.cards();
                alternative=match.alternative();
            }
            String answer=ChatAnswers.respond(cards,p,msg,alternative);
            if(answer.isEmpty() && ai && !cards.isEmpty()){
                var context=memory.context();
                context.set("current",p);
                answer=planner.advise(msg,context,cards,alternative);
            }
            if(answer.isBlank()) answer=summary(cards,p,detail);
            if(action.equals("search") && !p.path("exactOnly").asBoolean() && (cards.isEmpty()||!alternative.isEmpty()) && p.has("city") && !p.path("fixedCity").asBoolean()) p.put("askedCity",true);
            if(action.equals("search") && cards.isEmpty() && !p.path("flexHour").asBoolean() && p.has("hour") && p.path("fixedDate").asBoolean() && !p.path("exactOnly").asBoolean())
                p.put("askedHour",true).remove("askedCity");
            save(sid,owner,memory.next(msg,p,cards,req.eventId()));
            return new Reply(answer,mode,sid,cards,suggestions(cards,p,alternative));
        } catch(DateTimeException|IllegalArgumentException invalid) {
            return new Reply("Bạn ghi rõ ngày, số vé và ngân sách giúp mình nhé.",mode,sid,List.of());
        }
    }

    private Reply chooseEvent(String answer,String mode,String sid,Conversation memory){
        var choices=java.util.stream.IntStream.rangeClosed(1,memory.shown().size())
                .mapToObj(i->"Xem lựa chọn số "+i).toList();
        return new Reply(answer,mode,sid,List.of(),choices);
    }

    private synchronized void save(String sid,Long owner,Conversation conversation){
        if(sessions.size()>=1000) sessions.remove(sessions.keySet().iterator().next());
        sessions.put(sid,new Session(owner,System.currentTimeMillis()+1800000,conversation));
    }

    static String place(JsonNode p){
        String city=p.path("city").asText("");
        return city.isBlank()?"":" ở "+switch(ChatCatalog.cityName(city)){
            case "ho chi minh"->"TP.HCM"; case "ha noi"->"Hà Nội"; default->city;
        };
    }

    private static String summary(List<ChatCatalog.Card> cards,JsonNode p,boolean detail){
        if(cards.isEmpty()) return "Mình chưa tìm được vé khớp yêu cầu"+place(p)+". Bạn muốn thử ngày khác hay đổi thể loại?";
        if(detail) return "Bạn xem các hạng vé bên dưới nhé. Tổng tiền đã gồm phí dịch vụ.";
        var best=cards.stream().filter(c->c.quotes().stream().anyMatch(q->q.reason().isEmpty()))
                .min(Comparator.comparing(c->c.quotes().stream().filter(q->q.reason().isEmpty())
                        .map(ChatCatalog.Quote::total).min(Comparator.naturalOrder()).orElseThrow()));
        if(cards.size()>1 && best.isPresent()) return "Nếu ưu tiên chi phí, bạn có thể xem “"+best.get().title()+
                "”. Đây là một trong những lựa chọn có giá thấp nhất trong danh sách bên dưới, đã gồm phí.";
        return "Bạn xem thử lịch và giá bên dưới nhé. Tổng tiền đã gồm phí dịch vụ.";
    }

    private static List<String> suggestions(List<ChatCatalog.Card> cards,JsonNode p,String alternative){
        List<String> options=new ArrayList<>();
        if(cards.isEmpty() && p.has("hour") && p.path("fixedDate").asBoolean() && !p.path("exactOnly").asBoolean())
            return List.of("Xem giờ khác cùng ngày");
        if(p.path("exactOnly").asBoolean() && cards.isEmpty()) return List.of("Bắt đầu lại");
        if((cards.isEmpty() || !alternative.isBlank()) && p.hasNonNull("city") && !p.path("fixedCity").asBoolean()) options.add("Xem ở thành phố khác");
        if(p.has("city") && !p.path("fixedDate").asBoolean() && p.has("category") && !alternative.isBlank()) options.add("Còn tuần sau thì sao?");
        if(cards.size()>1) options.add("So sánh các lựa chọn");
        if(!cards.isEmpty()) options.add(cards.size()>1?"Xem chi tiết cái thứ hai":"Cách đặt vé");
        if(p.hasNonNull("from") && !p.path("fixedDate").asBoolean()) options.add("Còn tuần sau thì sao?");
        if(p.hasNonNull("category") && !p.path("fixedCategory").asBoolean()) options.add("Thể loại nào cũng được");
        if(p.hasNonNull("budget")) options.add("Không giới hạn ngân sách");
        return options.stream().distinct().limit(3).toList();
    }
}
