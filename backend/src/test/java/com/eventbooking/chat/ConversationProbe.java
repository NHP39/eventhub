package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

// Explicit -Dtest=ConversationProbe only. Synthetic prompts, no Spring application or production DB.
class ConversationProbe {
    final ObjectMapper mapper=new ObjectMapper();
    int remaining=12;
    JsonNode raw;
    class Provider extends GeminiPlanner {
        Provider(){super(mapper,System.getenv("GEMINI_API_KEY"),System.getenv("GEMINI_MODEL"));}
        @Override JsonNode plan(String message,LocalDate today,boolean page,JsonNode previous){
            assertTrue(remaining-->0);
            return raw=super.plan(message,today,page,previous);
        }
        @Override Advice advise(String message,JsonNode context,List<ChatCatalog.Card> cards,int limit){
            assertTrue(remaining-->0);
            return super.advise(message,context,cards,limit);
        }
    }
    @Test void transcript() throws Exception {
        assertNotNull(System.getenv("GEMINI_API_KEY"));
        var fixture=new ChatTest();
        fixture.setup();
        var db=fixture.db;
        db.sql("update events set status='DRAFT'").update();
        db.sql("update venues set city='Hà Nội'").update();
        db.sql("insert into venues values(2,'Nhà Văn Hóa','Q2','Đà Nẵng',true)").update();
        var today=LocalDate.now(com.eventbooking.service.EventRules.VIETNAM);
        var day=today.plusDays(8);
        String date=day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String next=day.plusDays(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        int i=3;
        for(String title:List.of("Vẽ tranh màu nước","Vẽ tranh sơn dầu","Vẽ tranh lụa","Vẽ tranh phong cảnh","Đêm nhạc acoustic","Cắm hoa đôi")){
            var start=day.plusDays(i==6?1:0).atTime(i==5?16:i==4?20:19,0);
            db.sql("insert into events(id,venue_id,title,start_time,end_time,sale_start_time,sale_end_time,status,category,description) values(?,?,?,?,?,?,?,'PUBLISHED',?,?)")
                .params(i,i==6||i==7?2:1,title,start,start.plusHours(2),today.minusDays(1).atStartOfDay(),start.minusHours(1),
                        i==7?"CONCERT":"WORKSHOP",i==8?"Cắm hoa theo cặp trong không gian yên tĩnh, phù hợp hẹn hò":title).update();
            db.sql("insert into ticket_categories values(?,?,'Standard',?,9,5,'AVAILABLE',1)")
                .params(i,i,switch(i){case 3->190000;case 4->140000;case 5->80000;case 6->120000;default->100000;}).update();
            i++;
        }
        var controller=new ChatController(fixture.catalog,new Provider(),new SecurityUtils());
        var http=new MockHttpServletRequest();
        String sid=null;
        for(String q:List.of("Gợi ý workshop yên tĩnh để hẹn hò ở Hà Nội, giải thích giúp mình.",
                "Vì sao bạn chọn sự kiện đó cho một cặp đôi?",
                "Tìm mới workshop vẽ tranh ở Hà Nội ngày "+date+" sau 18h cho 2 người, tổng dưới 450k.",
                "Có cái nào rẻ hơn?","So sánh các lựa chọn","Suất số 1","Tổng tiền hai vé bao nhiêu, gồm phí dịch vụ chưa?",
                "Thêm một bạn nữa","Bớt một bạn","Đổi sang Đà Nẵng ngày "+next+" sau 17h, vẫn vẽ tranh, tổng tối đa 300k.",
                "Có chỗ gửi xe miễn phí không?","Giảm ngân sách còn 50k cả nhóm, giữ nguyên các điều kiện khác.",
                "Thôi bỏ hết, tìm đêm nhạc ở Đà Nẵng cho một người.",
                "Tìm mới ở Hà Nội, thích vẽ màu nước, tư vấn giúp mình nên chọn workshop nào và vì sao?")){
            raw=null;
            long start=System.nanoTime();
            var r=controller.chat(new ChatController.Request(q,sid,null,true),http);
            sid=r.conversationId();
            var out=mapper.createObjectNode().put("q",q).put("answer",r.answer()).put("mode",r.mode()).put("ms",(System.nanoTime()-start)/1000000);
            if(raw!=null) out.set("planner",raw);
            var cards=out.putArray("cards");
            for(var c:r.cards()){
                var quote=c.quotes().getFirst();
                cards.add(c.id()+"x"+quote.quantity()+"="+quote.total());
            }
            System.out.println("TRANSCRIPT "+out);
            // Space independent questions to avoid consuming the next turn during transient cooldown.
            if(r.mode().equals("local") && raw==null || q.startsWith("Gợi ý")) Thread.sleep(5200);
        }
    }
}
