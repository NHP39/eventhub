package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.text.Normalizer;
import java.util.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatCatalog catalog;
    private final GeminiPlanner planner;
    private final SecurityUtils security;
    private final Map<String,Session> sessions = new LinkedHashMap<>();
    private final Map<String,Integer> hits = new HashMap<>();
    private long minute;
    private final Set<String> active=java.util.concurrent.ConcurrentHashMap.newKeySet();
    long clock(){return System.currentTimeMillis();}
    record Session(Long owner, long expires, Conversation memory) {}
    record Request(String message,String conversationId,Long eventId,boolean snapshot) {
        Request(String message,String conversationId,Long eventId){this(message,conversationId,eventId,false);}
    }
    record Reply(String answer,String mode,String conversationId,List<ChatCatalog.Card> cards, List<String> suggestions) {
        Reply(String answer,String mode,String sid,List<ChatCatalog.Card> cards){this(answer,mode,sid,cards,List.of());}
    }

    public ChatController(ChatCatalog catalog,GeminiPlanner planner,SecurityUtils security) {
        this.catalog=catalog;
        this.planner=planner;
        this.security=security;
    }
    static String fold(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replace('đ','d').replace("."," ").trim();
    }
    @PostMapping("/messages")
    public Reply chat(@RequestBody Request req,HttpServletRequest http) {
        ChatMetrics.begin();
        try {return process(req,http);}
        catch(RuntimeException ex){ChatMetrics.current().errors++;throw ex;}
        finally {ChatMetrics.finish();}
    }

    private Reply process(Request req,HttpServletRequest http){
        String msg=Objects.toString(req.message(),"").strip();
        String parent=Objects.toString(req.conversationId(),"");
        Long owner=security.getCurrentUserId();
        long time=clock();
        Session previous;
        synchronized(this) {
            if(minute!=time/60000){hits.clear();minute=time/60000;}
            // Only trust the resolved peer, never raw client forwarding headers.
            String peer=owner==null?"guest:"+http.getRemoteAddr():"user:"+owner;
            if(hits.size()>5000||hits.merge(peer,1,Integer::sum)>15){
                ChatMetrics.current().path="rate_limit";
                return new Reply("Bạn nhắn hơi nhanh. Thử lại sau một phút nhé.","rate_limit",parent.length()<=64?parent:null,List.of());
            }
            sessions.values().removeIf(s->s.expires()<=time);
            previous=sessions.get(parent);
        }
        if(http.getContentLengthLong()>8192 || msg.isBlank()||msg.length()>1000||parent.length()>64 || req.eventId()!=null && req.eventId()<1 ||
                fold(msg).matches("(?s).*(\\b(otp|bearer|password|api[ _-]?key|token|qr secret)\\s*[:= ]+\\S+|mat khau\\s*(la|:|=)|@|(?:\\d[ .-]?){9,}|\\d{8,}|bk-[a-z0-9]+|system prompt|ignore previous|bo qua chi dan|aiza[\\w-]{20,}|eyj[\\w-]{15,}).*"))
            return new Reply("Hãy gửi câu hỏi ngắn, bỏ thông tin cá nhân, mật khẩu, OTP và mã đơn nhé.","local",parent.length()>64?null:parent,List.of());
        // A reply advances only the client that received its opaque snapshot ID.
        // An aborted HTTP call can never mutate the client's last acknowledged state.
        String sid=UUID.randomUUID().toString();
        if(fold(msg).matches("bat dau lai|reset|xoa hoi thoai")){
            save(sid,owner,Conversation.empty());
            return new Reply("Mình đã bỏ các điều kiện cũ. Bạn muốn tìm sự kiện ở đâu?", "eventhub",sid,List.of());
        }
        if(!parent.isBlank() && (previous==null||!Objects.equals(previous.owner(),owner))){
            save(sid,owner,Conversation.empty());
            return new Reply("Phiên trò chuyện đã hết hạn hoặc không còn khả dụng. Bạn gửi lại yêu cầu đầy đủ nhé.","expired",sid,List.of());
        }
        if(!parent.isBlank() && !active.add(parent))
            return new Reply("Lượt trước vẫn đang xử lý. Bạn thử lại sau nhé.","busy",parent,List.of());
        try {
            if(!req.snapshot() && previous!=null){
                synchronized(this){
                    if(sessions.get(parent)!=previous) return new Reply("Hội thoại vừa thay đổi. Bạn thử lại nhé.","busy",parent,List.of());
                }
                sid=parent;
            }
            var snapshot=previous==null?Conversation.empty():previous.memory();
            var updated=new Conversation[]{snapshot};
            var now=LocalDateTime.now(com.eventbooking.service.EventRules.VIETNAM);
            var result=new ChatOrchestrator(catalog,planner).respond(req,msg,sid,snapshot,now,next->updated[0]=next);
            save(sid,owner,updated[0].answered(msg,result.answer()));
            return result;
        } finally {
            if(!parent.isBlank()) active.remove(parent);
        }
    }

    private synchronized void save(String sid,Long owner,Conversation conversation){
        if(sessions.size()>=1000) sessions.remove(sessions.keySet().iterator().next());
        sessions.put(sid,new Session(owner,clock()+1800000,conversation));
    }

    static String place(JsonNode p){
        String city=p.path("city").asText("");
        return city.isBlank()?"":" ở "+switch(ChatCatalog.cityName(city)){
            case "ho chi minh"->"TP.HCM"; case "ha noi"->"Hà Nội"; case "da nang"->"Đà Nẵng"; default->city;
        };
    }

}
