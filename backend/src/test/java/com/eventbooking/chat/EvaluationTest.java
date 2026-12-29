package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EvaluationTest {
    @SuppressWarnings("unchecked")
    static Map<String,ChatController.Session> sessions(ChatController api){
        return (Map<String,ChatController.Session>)org.springframework.test.util.ReflectionTestUtils.getField(api,"sessions");
    }

    @ParameterizedTest(name="case {0}")
    @ValueSource(ints={1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32,33,34,35,36,37,38,39,40,41,42,43,44,45,46,47,48,49,50})
    void scenario(int n) throws Exception {
        var fixture=new ChatTest();
        fixture.setup();
        var db=fixture.db;
        var today=LocalDate.now(com.eventbooking.service.EventRules.VIETNAM);
        var day=today.plusDays(13-today.getDayOfWeek().getValue());
        db.sql("update events set status='DRAFT'").update();
        db.sql("update venues set city='Hà Nội'").update();
        int i=3;
        for(String desc:List.of("Vẽ tranh canvas","Làm bánh","Cắm hoa hẹn hò","Xâu vòng gia đình")){
            db.sql("insert into events(id,venue_id,title,start_time,end_time,sale_start_time,sale_end_time,status,category,description) values(?,1,?,?,?,?,?,'PUBLISHED','WORKSHOP',?)")
                .params(i,"Studio "+i,day.atTime(18,0),day.atTime(20,0),today.minusDays(1).atStartOfDay(),day.atStartOfDay(),desc).update();
            db.sql("insert into ticket_categories values(?,?,'VIP',?,5,5,'AVAILABLE',1)").params(i,i,i==6?0:100000).update();
            i++;
        }
        switch(n){
            case 40 -> db.sql("update zones set is_active=false").update();
            case 41 -> db.sql("update events set status='CANCELLED' where id=3").update();
            case 42 -> db.sql("update events set sale_start_time=?").param(day.atStartOfDay()).update();
        }
        var fields=Files.readAllLines(Path.of("src/test/java/com/eventbooking/chat/evaluation.txt")).get(n-1).split("\\|");
        String question=fields[0].replace("DATE",day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM")));
        var planner=mock(GeminiPlanner.class);
        var controller=new ChatController(fixture.catalog,planner,new SecurityUtils());
        var http=new MockHttpServletRequest();
        var mapper=new ObjectMapper();
        String sid=null;
        boolean follow=n>=17 && n<=26 || n==37;
        if(follow){
            when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(mapper.createObjectNode().put("action","search").put("context","fresh").put("category","WORKSHOP").put("quantity",2));
            sid=controller.chat(new ChatController.Request("Tìm workshop cho hai người",null,null),http).conversationId();
        }
        var parts=fields[1].split(",");
        var node=mapper.createObjectNode().put("action",parts[0]).put("context","fresh");
        for(int k=1;k<parts.length;k++){
            var pair=parts[k].split(":");
            String key=pair[0],v=pair[1];
            if(v.matches("[0-9]+")) node.put(key,Integer.parseInt(v));
            else if(v.equals("true")) node.put(key,true);
            else node.put(key,v.equals("day")?day.toString():v.equals("tomorrow")?today.plusDays(1).toString():v);
        }
        if(parts[0].equals("bad")) node.put("action","search").put("quantity","xx");
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(parts[0].equals("offline")?null:node);
        var reply=controller.chat(new ChatController.Request(question,sid,null),http);
        long expected=Long.parseLong(fields[2]);
        var cards=reply.cards();
        if(expected==0) assertTrue(cards.isEmpty());
        else if(expected>1000) assertEquals(expected,cards.getFirst().quotes().getFirst().total().longValueExact());
        else if(follow && n!=21 && n!=22 && n!=37) assertEquals(expected,cards.getFirst().quotes().getFirst().quantity());
        else assertEquals(expected,cards.getFirst().id());
        assertTrue(cards.size()<=3);
        if(n==37) assertTrue(reply.answer().contains("giá") || reply.answer().contains("tiết kiệm"));
        if(n==32) assertTrue(reply.answer().contains("220.000"));
        var answer=reply.answer();
        assertFalse(answer.isBlank());
        assertFalse(answer.contains("Secret")||answer.contains("null")||answer.contains("123456"));
        assertTrue(reply.suggestions().size()<=3);
        if(n==43||n==44){
            verifyNoInteractions(planner);
            assertTrue(sessions(controller).isEmpty());
            assertTrue(answer.contains("bỏ thông tin cá nhân"));
            return;
        }
        var memory=sessions(controller).get(reply.conversationId()).memory();
        var p=memory.filters();
        if(n==25){
            assertTrue(answer.contains("bỏ các điều kiện"));
            assertTrue(p.isEmpty() && memory.shown().isEmpty() && memory.recent().isEmpty());
            assertNotEquals(sid,reply.conversationId());
            return;
        }
        if(n==45||n==46){
            assertEquals("local",reply.mode());
            assertFalse(answer.contains("ID") || answer.contains("prompt"));
            assertTrue(memory.shown().isEmpty() && memory.focus()==null);
            assertFalse(p.has("eventId")||p.has("choice"));
            return;
        }
        assertEquals(n>=47?"local":Set.of(17,18,37).contains(n)?"eventhub":"gemini",reply.mode());
        assertEquals(n==37?"compare":n==26?"detail":"search",p.path("action").asText());
        if(n<47 && !Set.of(17,18,37).contains(n)){
            node.fields().forEachRemaining(e->{
                if(!Set.of("context","choice").contains(e.getKey()))
                    assertEquals(e.getValue().asText(),p.path(e.getKey()).asText(),e.getKey());
            });
        }
        assertEquals(p,memory.applied());
        if(follow && n!=21) assertEquals("WORKSHOP",p.path("category").asText());
        if(n==21) assertFalse(p.has("category")||p.has("quantity"));
        if(n==19) assertEquals(DayOfWeek.SATURDAY,day.getDayOfWeek());
        if(n>=47) assertEquals(List.of("cam hoa","xau vong","ve tranh","lam banh").get(n-47),p.path("activity").asText());
        int qty=switch(n){
            case 17->3;
            case 9,10,19,20,22,23,24,26,27,28,29,30,32,37->2;
            case 39->6;
            default->1;
        };
        assertEquals(qty,p.path("quantity").asInt(1));
        var ids=switch(n){
            case 9,11,15,17,18,19,23,34,37->List.of(3L,4L,5L);
            case 24,33,35->List.of(6L,3L,4L);
            case 36->List.of(5L,3L,4L);
            case 26,28,29,32->List.of(3L);
            default->expected==0?List.<Long>of():List.of(expected);
        };
        assertEquals(ids,cards.stream().map(ChatCatalog.Card::id).toList());
        assertEquals(n==26?List.of(3L,4L,5L):ids,memory.shown().stream().map(Conversation.Ref::id).toList());
        if(ids.size()==1) assertEquals(ids.getFirst(),memory.focus().id());
        else assertNull(memory.focus());
        if(n==37) assertEquals(memory.shown(),memory.compared());
        if(ids.isEmpty()){
            assertTrue(answer.contains("chưa tìm")||answer.contains("chưa thấy"),answer);
            assertFalse(answer.contains("Studio")||answer.contains("đã gồm phí"));
            if(n==10||n==20) assertTrue(answer.contains("Huế"));
            if(n==27||n==30) assertTrue(answer.contains("ngân sách"));
        } else if(n==32){
            assertTrue(answer.contains("2 × 100.000") && answer.contains("2 × 10.000") && answer.contains("220.000"));
        } else if(n==37){
            for(long id:ids) assertTrue(answer.contains("Studio "+id));
            assertTrue(answer.contains("220.000"));
        } else if(n==26) assertTrue(answer.contains("220.000"));
        else if(n==24||n==33) assertTrue(answer.contains("Studio 6") && answer.contains("đã gồm phí"));
        else assertTrue(answer.contains(ids.size()+" lựa chọn") && answer.contains("chưa giữ vé"),answer);
        for(var card:cards){
            assertEquals("Studio "+card.id(),card.title());
            assertEquals("Hà Nội",card.city());
            assertTrue(card.venue().contains("Hall"));
            assertEquals(day.atTime(18,0),card.start());
            assertEquals("",card.status());
            assertEquals(1,card.quotes().size());
            var q=card.quotes().getFirst();
            assertEquals("VIP",q.name());
            assertEquals(qty,q.quantity());
            assertEquals("",q.reason());
            assertEquals(5,q.remaining());
            assertEquals(5,q.limit());
            assertEquals(card.id()==6?0:100000,q.price().longValueExact());
            assertEquals(card.id()==6?0:10000L*qty,q.fees().longValueExact());
            assertEquals(card.id()==6?0:110000L*qty,q.total().longValueExact());
            if(p.has("budget")){
                long cap=p.path("budget").asLong()*(p.path("perTicket").asBoolean()?qty:1);
                assertTrue(q.total().longValueExact()<=cap-(p.path("strict").asBoolean()?1:0));
            }
        }
    }
}
