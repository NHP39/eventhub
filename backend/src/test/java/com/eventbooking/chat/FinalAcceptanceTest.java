package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

// Replay sanitized provider responses with relative fixture dates. No network.
class FinalAcceptanceTest {
    @Test void capturedPlannerResponses() throws Exception {
        var mapper=new ObjectMapper();
        var planner=org.mockito.Mockito.mock(GeminiPlanner.class);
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
                        i==7?"CONCERT":"WORKSHOP",i==8?"Cắm hoa theo cặp trong không gian yên tĩnh, phù hợp hẹn hò":i==3?"Hướng dẫn pha màu nước từng bước cho người mới bắt đầu":title).update();
            db.sql("insert into ticket_categories values(?,?,'Standard',?,9,5,'AVAILABLE',1)")
                .params(i,i,switch(i){case 3->190000;case 4->140000;case 5->80000;case 6->120000;default->100000;}).update();
            i++;
        }
        var controller=new ChatController(fixture.catalog,planner,new SecurityUtils());
        var http=new MockHttpServletRequest();
        String sid=null;
        var questions=List.of("Gợi ý workshop yên tĩnh để hẹn hò ở Hà Nội, giải thích giúp mình.",
                "Vì sao bạn chọn sự kiện đó cho một cặp đôi?",
                "Tìm mới workshop vẽ tranh ở Hà Nội ngày "+date+" sau 18h cho 2 người, tổng dưới 450k.",
                "Đổi sang Đà Nẵng ngày "+next+", giữ các điều kiện còn lại.",
                "Giảm ngân sách còn tối đa 260k cả nhóm.",
                "Giờ phải dưới 260k cả nhóm, không được bằng.",
                "Giảm ngân sách còn 50k cả nhóm, giữ nguyên các điều kiện khác.");
        var plans=List.of(
            "{\"action\": \"search\", \"context\": \"fresh\", \"category\": \"WORKSHOP\", \"city\": \"Hà Nội\", \"preferences\": \"yên tĩnh\", \"delta\": 0, \"choice\": 1, \"startMinute\": 0}",
            "{\"action\": \"search\", \"context\": \"fresh\", \"category\": \"WORKSHOP\", \"city\": \"Hà Nội\", \"preferences\": \"yên tĩnh, hẹn hò\", \"sort\": \"relevance\", \"keyword\": \"\"}",
            "{\"action\": \"search\", \"context\": \"fresh\", \"category\": \"WORKSHOP\", \"activity\": \"vẽ tranh\", \"city\": \"Hà Nội\", \"from\": \"2027-01-06\", \"to\": \"2027-01-06\", \"startMinute\": 1080}",
            "{\"action\": \"search\", \"context\": \"update\", \"city\": \"Đà Nẵng\", \"from\": \"2027-01-07\", \"to\": \"2027-01-07\"}",
            "{\"action\": \"search\", \"context\": \"update\", \"budget\": 260000, \"strict\": true}",
            "{\"action\": \"search\", \"context\": \"update\", \"budget\": 260000, \"strict\": true}",
            "{\"action\": \"search\", \"context\": \"update\", \"budget\": 50000, \"strict\": true}");
        for(int n=0;n<plans.size();n++){
            var plan=mapper.readTree(plans.get(n));
            if(plan.has("from")) {
                var selected=n==2?day:day.plusDays(1);
                ((com.fasterxml.jackson.databind.node.ObjectNode)plan).put("from",selected.toString()).put("to",selected.toString());
            }
            String question=questions.get(n);
            org.mockito.Mockito.when(planner.plan(org.mockito.ArgumentMatchers.eq(question),
                    org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyBoolean(),
                    org.mockito.ArgumentMatchers.any())).thenReturn(plan);
            var reply=controller.chat(new ChatController.Request(question,sid,null,true),http);
            sid=reply.conversationId();
            var filters=EvaluationTest.sessions(controller).get(sid).memory().filters();
            if(n<2){
                assertTrue(reply.cards().isEmpty());
                assertTrue(reply.answer().contains("chưa xác định"));
                continue;
            }
            assertEquals(2,filters.path("quantity").asInt());
            assertEquals(1081,filters.path("startMinute").asInt());
            assertEquals("vẽ tranh",filters.path("activity").asText());
            assertEquals(n==2?"Hà Nội":"Đà Nẵng",filters.path("city").asText());
            assertEquals(n<4?450000:n<6?260000:50000,filters.path("budget").asInt());
            if(n==4 || n==5) assertEquals(n==5,filters.path("strict").asBoolean());
            var totals=reply.cards().stream().map(c->c.quotes().getFirst().total().intValueExact()).toList();
            assertEquals(n==2?List.of(400000,300000):n<=4?List.of(260000):List.of(),totals);
            if(n>=5) assertTrue(reply.answer().contains("chưa tìm"));
        }
    }
}
