package com.eventbooking.chat;

import com.eventbooking.chat.ChatController.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;
import static com.eventbooking.chat.ChatController.*;

record ChatOrchestrator(ChatCatalog catalog,GeminiPlanner planner) {
    interface Save { void accept(Conversation next); }

    private static final Map<String,String> HELP = Map.ofEntries(
        Map.entry("checkin","Mỗi vé check-in một lần, từ 12 giờ trước lúc bắt đầu đến trước khi sự kiện kết thúc."),
        Map.entry("book","Đăng nhập → mở sự kiện → Mua vé ngay → chọn ngày nếu cần → mở hạng vé và nhấn + → Đặt vé ngay. Kiểm tra tổng tiền ở trang đơn trước khi thanh toán."),
        Map.entry("invalidDate","Ngày này không hợp lệ. Bạn nhập lại theo dạng ngày/tháng/năm nhé."),
        Map.entry("clarifySearch","Mình chưa xác định được yêu cầu mới. Bạn cho mình biết loại sự kiện, thành phố và ngày muốn đi nhé."),
        Map.entry("fees","Giá niêm yết là tiền vé. EventHub tính thêm phí dịch vụ cho mỗi vé trả phí. Vé miễn phí có tổng tiền 0đ. Bạn mở sự kiện hoặc cho mình biết tên để mình tra tổng tiền nhé."),
        Map.entry("charged","Bạn đừng thanh toán lại ngay để tránh trả tiền hai lần. Hãy kiểm tra trạng thái trong Vé của tôi và lịch sử giao dịch ZaloPay. Nếu tiền đã bị trừ mà đơn vẫn chờ thanh toán, hãy giữ biên nhận để liên hệ hỗ trợ. Đừng gửi mã giao dịch vào chat."),
        Map.entry("pay","Mở Vé của tôi → chọn đơn chờ thanh toán → Thanh toán để đến ZaloPay. Thời hạn giữ vé tối đa 15 phút và không vượt giờ bắt đầu, kể cả khi đã đóng bán. Nếu đã bị trừ tiền, kiểm tra lại trạng thái đơn trước khi thử lại."),
        Map.entry("cancel","Vào Vé của tôi → chọn đơn chờ thanh toán → Hủy đơn. Đơn miễn phí đã xác nhận không thể tự hủy. Với sự kiện bị hủy, hãy kiểm tra email thông báo. Mình chưa thể xác nhận lúc tiền về tài khoản."),
        Map.entry("qr","Đăng nhập bằng tài khoản đã đặt vé, rồi vào Vé của tôi → mở đơn đã xác nhận → Vé điện tử → In / Lưu PDF. Không chia sẻ mã QR của bạn."),
        Map.entry("favorite","Đăng nhập, mở sự kiện rồi nhấn biểu tượng trái tim. Bạn có thể xem lại trong mục Yêu thích."),
        Map.entry("password","Chọn Quên mật khẩu trên trang đăng nhập và làm theo hướng dẫn qua email. Đừng gửi mã xác minh vào chat."),
        Map.entry("register","Chọn Đăng nhập → Đăng ký ngay, điền thông tin và xác minh email theo hướng dẫn."),
        Map.entry("order","Bạn có thể kiểm tra trạng thái từng đơn trong Vé của tôi. Chat không hiển thị thông tin giao dịch."),
        Map.entry("clarify","Ngân sách bạn muốn tính cho cả nhóm hay cho mỗi vé?"),
        Map.entry("help","Mình có thể tìm sự kiện, tra giá và hướng dẫn mua vé. Bạn thử hỏi “Cuối tuần này ở TP.HCM có gì?” hoặc “Cách đặt vé?” nhé.")
    );

    Reply respond(Request req,String msg,String sid,Conversation memory,LocalDateTime now,Save save){
        String text=fold(msg).replaceAll("\\s+"," ");
        var day=now.toLocalDate();
        boolean parking=text.matches("(?:co )?(?:cho |bai )?(?:gui|do|dau) xe(?: mien phi)?(?: khong)?[?.! ]*");
        boolean policyDetail=parking && (memory.focus()!=null || req.eventId()!=null);
        boolean fast=policyDetail || ChatIntent.fast(text,memory,req.eventId());
        ChatPlan aiPlan=null;
        if(!fast){
            var raw=planner.plan(msg,day,req.eventId()!=null,memory.context());
            if(raw!=null) try {
                aiPlan=ChatPlan.parse(raw,memory.shown().size()).withExplicitLimit(msg);
            } catch(IllegalArgumentException|DateTimeException rejected){
                ChatMetrics.current().rejected++;
            }
        }
        boolean ai=aiPlan!=null;
        String mode=fast?"eventhub":ai?"gemini":"local";
        ChatMetrics.current().path=mode;
        ObjectNode p;
        ObjectNode plan;
        if(ai){
            if(aiPlan.context()==ChatPlan.Context.reset || aiPlan.context()==ChatPlan.Context.fresh){
                memory=Conversation.empty();
                if(aiPlan.action()==ChatPlan.Action.search) save.accept(memory);
            }
            boolean newSearch=aiPlan.action()==ChatPlan.Action.search &&
                    aiPlan.terms().keySet().stream().anyMatch(Set.of("category","activity","city","keyword","venue")::contains);
            if(aiPlan.context()==ChatPlan.Context.reset && !newSearch) {
                save.accept(memory);
                return new Reply("Mình đã bỏ các điều kiện cũ.",mode,sid,List.of());
            }
            p=aiPlan.apply(memory);
            if(aiPlan.action()==ChatPlan.Action.search) ChatIntent.exclusiveHour(p,text);
            if(p.has("startMinute")) p.put("hour",p.path("startMinute").asInt()/60);
            plan=p;
        } else if(policyDetail){
            plan=com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().put("action","detail").put("followUp",true);
            p=memory.resolve(plan,msg,day);
        } else {
            if(ChatIntent.multipleAmounts(msg))
                return new Reply("Bạn cho mình một mức ngân sách tối đa và nói rõ tính cho cả nhóm hay mỗi người nhé.",mode,sid,List.of());
            var basic=memory.fallback(msg,req.eventId()!=null,day);
            plan=memory.direct(msg,req.eventId(),day,basic);
            if(plan==null) plan=basic;
            p=memory.resolve(plan,msg,day);
            if("search".equals(p.path("action").asText()) && !plan.path("followUp").asBoolean()
                    && !p.has("activity") && !p.has("category") && !p.has("city") && !p.has("from")
                    && !text.matches(".*(su kien|show|goi y).*")) p.put("action","clarifySearch");
        }
        if(p.path("quantity").asLong(1)>10000) return new Reply("Bạn kiểm tra lại số lượng vé nhé.",mode,sid,List.of());
        if(p.path("quantity").asInt(1)<1) return new Reply("Bạn muốn tính lại cho bao nhiêu người? Mỗi lần cần ít nhất một vé.",mode,sid,List.of());
        String action=p.path("action").asText();
        if(action.equals("chooseEvent")){
            var choices=java.util.stream.IntStream.rangeClosed(1,memory.shown().size())
                    .mapToObj(i->"Số "+i+" — "+msg).toList();
            return new Reply("Bạn đang hỏi về suất nào?",mode,sid,List.of(),choices);
        }
        if(action.equals("social")){
            String reply=fold(msg).contains("cam on")?"Rất vui vì giúp được bạn! Chúc bạn đi chơi vui nhé.":
                    "Chào bạn! Bạn đang muốn đi đâu hay cần mình giúp chọn vé?";
            return new Reply(reply,mode,sid,List.of());
        }
        if(HELP.containsKey(action)){
            if(action.equals("clarify")) save.accept(memory.next(msg,p,List.of(),req.eventId()));
            return new Reply(HELP.get(action),mode,sid,List.of(),action.equals("clarify")?
                    List.of("Cả nhóm","Mỗi người"):List.of());
        }
        try {
            List<ChatCatalog.Card> cards;
            List<ChatCatalog.Card> candidates=List.of();
            String alternative="";
            ObjectNode applied=p;
            boolean detail=action.equals("detail");
            if(detail){
                int choice=plan.path("choice").asInt();
                if(choice>memory.shown().size() && !memory.shown().isEmpty())
                    return chooseEvent("Danh sách vừa rồi có "+memory.shown().size()+" lựa chọn. Bạn muốn xem mục nào?",mode,sid,memory);
                Long id=memory.target(plan,req.eventId());
                if(id==null && (!plan.has("keyword") || plan.path("followUp").asBoolean()) && memory.shown().size()>1)
                    return chooseEvent("Bạn đang hỏi về suất nào?",mode,sid,memory);
                if(id==null && (plan.path("choice").asInt()!=0 || p.path("keyword").asText("").isBlank()))
                    return new Reply("Bạn muốn xem sự kiện nào? Bạn có thể nói tên hoặc số thứ tự trong danh sách vừa rồi.",mode,sid,List.of());
                var query=p.deepCopy();
                query.remove("budget");
                if(id!=null) query.remove(List.of("from","to","hour"));
                cards=catalog.find(query,id,now);
            } else if(action.equals("compare") && plan.hasNonNull("compareActivity")){
                var original=memory.filters().deepCopy().put("action","search").put("cheapest",true).put("resultCount",1);
                original.set("quantity",p.get("quantity"));

                var other=p.deepCopy().put("action","search").put("cheapest",true).put("resultCount",1)
                        .put("activity",plan.path("compareActivity").asText());
                other.remove("keyword");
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
                if(ChatIntent.refs(text).stream().mapToInt(Integer::intValue).max().orElse(0)>memory.shown().size())
                    return new Reply("Danh sách vừa rồi chỉ có "+memory.shown().size()+" lựa chọn. Bạn muốn so sánh mục nào?",mode,sid,List.of());
                var query=p.deepCopy().put("action","detail");
                query.remove(List.of("budget","from","to"));
                cards=catalog.compare(query,memory.shown(),now);
                if(cards.size()!=memory.shown().size()) return new Reply("Danh sách sự kiện vừa thay đổi. Bạn tìm lại trước khi so sánh nhé.",mode,sid,List.of());
            } else {
                var match=catalog.recommend(p,now);
                candidates=match.cards().stream().limit(10).toList();
                cards=candidates.stream().limit(p.path("resultCount").asInt(3)).toList();
                alternative=match.alternative();
                applied=match.applied();
            }
            String answer=ChatAnswers.respond(cards,p,msg,alternative);
            String ask=p.path("ask").asText();
            boolean compare=action.equals("compare");
            if(ai && (compare || action.equals("search")) && alternative.isBlank() && !cards.isEmpty()
                    && !p.path("cheapest").asBoolean() && !p.path("sort").asText().equals("earliest")
                    && !ask.contains("price") && !ChatIntent.priceQuestion(text)
                    && (ask.contains("advice") || !compare && (p.has("preferences") || p.has("purpose")))){
                var advice=planner.advise(msg,p,compare?cards:candidates,cards.size());
                if(advice!=null){
                    if(!compare) cards=advice.cards();
                    answer=advice.answer()+(compare?"\n"+answer:"");
                    ChatMetrics.current().answer="advisor+backend";
                }
            }
            if(answer.isBlank()) answer=summary(cards,p,detail);
            if(action.equals("search") && !p.path("exactOnly").asBoolean() && cards.isEmpty() && !p.path("flexHour").asBoolean() && p.has("city") && !p.path("fixedCity").asBoolean()) p.put("askedCity",true);
            if(action.equals("search") && cards.isEmpty() && !p.path("flexHour").asBoolean() && p.has("hour") && p.path("fixedDate").asBoolean() && !p.path("exactOnly").asBoolean())
                p.put("askedHour",true).remove("askedCity");
            if(action.equals("search") && cards.isEmpty() && !p.path("flexHour").asBoolean() && p.has("budget") && !p.has("askedCity") && !p.has("askedHour") && !p.path("exactOnly").asBoolean()) p.put("askedBudget",true);
            save.accept(memory.next(msg,p,cards,req.eventId(),applied));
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

    private static String summary(List<ChatCatalog.Card> cards,JsonNode p,boolean detail){
        if(cards.isEmpty()) return "Mình chưa tìm được vé khớp yêu cầu"+place(p)+". Bạn muốn thử ngày khác hay đổi thể loại?";
        if(detail) return "Bạn xem các hạng vé bên dưới nhé. Tổng tiền đã gồm phí dịch vụ.";
        return "Mình tìm được "+cards.size()+" lựa chọn phù hợp. Giá bên dưới là tổng dự kiến đã gồm phí, chưa giữ vé.";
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
