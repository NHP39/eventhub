package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import java.util.*;
import java.time.LocalDateTime;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatSafetyTest {
    final ObjectMapper mapper=new ObjectMapper();
    final ChatTest fixture=new ChatTest();
    final SecurityUtils security=mock(SecurityUtils.class);
    final GeminiPlanner planner=mock(GeminiPlanner.class);
    final MockHttpServletRequest http=new MockHttpServletRequest();
    ChatController controller;
    long time=1;
    @BeforeEach void setup(){
        fixture.setup();
        controller=new ChatController(fixture.catalog,planner,security){
            @Override long clock(){return time;}
        };
    }
    ChatController.Reply send(String msg,String parent){
        return controller.chat(new ChatController.Request(msg,parent,null,true),http);
    }

    @Test void invalidPlans(){
        for(String invalid:List.of("\"quantity\":0","\"quantity\":1.5","\"quantity\":\"2\"","\"budget\":-1",
                "\"from\":\"2027-02-30\"","\"to\":\"2027-02-01\",\"from\":\"2027-02-02\"",
                "\"choice\":3","\"id\":7","\"category\":\"BAD\"","\"startMinute\":1500",
                "\"keyword\":\"drop table events\"","\"resultCount\":9","\"strict\":\"false\"")){
            assertThrows(RuntimeException.class,()->ChatPlan.parse(mapper.readTree(
                    "{\"action\":\"search\",\"context\":\"fresh\","+invalid+"}"),2),invalid);
        }
    }

    @Test void groundedEvidenceOnly() throws Exception {
        var cards=fixture.catalog.find(mapper.createObjectNode().put("action","search"),null,fixture.now);
        var result=mapper.readTree("{\"picks\":[{\"id\":1,\"evidence\":\"Live\"}]}");
        assertNotNull(GeminiPlanner.ground(result,cards,1));
        assertNull(GeminiPlanner.ground(mapper.readTree("{\"picks\":[{\"id\":2,\"evidence\":\"Live\"}]}"),cards,1));
        assertNull(GeminiPlanner.ground(mapper.readTree("{\"picks\":[{\"id\":1,\"evidence\":\"Gửi xe miễn phí\"}]}"),cards,1));
    }

    @Test void ownershipAndTimeout(){
        when(security.getCurrentUserId()).thenReturn(1L);
        var sid=send("Cách đặt vé",null).conversationId();
        when(security.getCurrentUserId()).thenReturn(2L);
        assertEquals("expired",send("1",sid).mode());
        when(security.getCurrentUserId()).thenReturn(1L);
        time+=1800000;
        assertEquals("expired",send("1",sid).mode());
        verifyNoInteractions(planner);
    }

    @Test void snapshotsAreIsolatedAndRetryDoesNotAddTwice(){
        var db=fixture.db;
        db.sql("update events set start_time='2099-01-01 12:00',end_time='2099-01-01 14:00',sale_end_time='2099-01-01 10:00'").update();
        String sid=send("Tìm concert 1 vé",null).conversationId();
        for(int i=0;i<2;i++) assertEquals(2,send("Thêm một bạn",sid).cards().getFirst().quotes().getFirst().quantity());
        assertTrue(send("1",send("Bắt đầu lại",sid).conversationId()).cards().isEmpty());
    }

    @Test void concurrencyOnlyBlocksSameConversation() throws Exception {
        var started=new CountDownLatch(1);
        var finish=new CountDownLatch(1);
        var id=send("Cách đặt vé",null).conversationId();
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenAnswer(i->{
            started.countDown();finish.await(4,TimeUnit.SECONDS);return null;
        });
        var first=CompletableFuture.supplyAsync(()->send("Tìm concert",id));
        try{
            assertTrue(started.await(2,TimeUnit.SECONDS));
            assertEquals("busy",send("Cách đặt vé",id).mode());
            assertEquals("eventhub",send("Cách đặt vé",null).mode());
        }finally{finish.countDown();}
        first.get(3,TimeUnit.SECONDS);
    }

    @Test void updateOnlyChangesRequestedFields() throws Exception {
        var memory=Conversation.empty();
        for(String patch:List.of("\"city\":\"HN\",\"quantity\":2,\"activity\":\"làm nến\"",
                "\"from\":\"2099-01-01\"","\"delta\":1","\"budget\":800000","\"sort\":\"cheapest\"","\"activity\":\"làm gốm\"")){
            var plan=ChatPlan.parse(mapper.readTree("{\"action\":\"search\",\"context\":\"update\","+patch+"}"),0);
            memory=memory.next("test",plan.apply(memory),List.of(),null);
        }
        assertEquals(3,memory.filters().path("quantity").asInt());
        assertEquals("HN",memory.filters().path("city").asText());
        assertEquals(800000,memory.filters().path("budget").asInt());
        assertEquals("2099-01-01",memory.filters().path("from").asText());
        var fresh=ChatPlan.parse(mapper.readTree("{\"action\":\"search\",\"context\":\"fresh\",\"city\":\"Đà Nẵng\",\"category\":\"CONCERT\"}"),0);
        assertFalse(fresh.apply(memory).has("budget"));
    }

    @Test void timeoutBadJsonAndRateLimitUseFallback(){
        var builder=org.springframework.web.client.RestClient.builder().baseUrl("https://fixture.invalid");
        var server=org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        var client=new GeminiPlanner(mapper,"fixture","fixture",builder.build());
        var api=new ChatController(fixture.catalog,client,security);
        server.expect(request->{}).andRespond(request->{throw new java.net.SocketTimeoutException();});
        server.expect(request->{}).andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{invalid\"}]}}]}",org.springframework.http.MediaType.APPLICATION_JSON));
        server.expect(request->{}).andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(
                org.springframework.http.HttpStatus.TOO_MANY_REQUESTS));
        for(int i=0;i<4;i++){
            var reply=api.chat(new ChatController.Request("Tìm workshop",null,null),http);
            assertEquals("local",reply.mode());
            assertFalse(reply.answer().isBlank());
        }
        server.verify();
    }

    @Test void venueAndTierMustBeActive(){
        var p=ChatIntent.local("Tìm concert",false,fixture.now.toLocalDate());
        fixture.db.sql("update venues set is_active=false").update();
        assertTrue(fixture.catalog.find(p,null,fixture.now).isEmpty());
        fixture.db.sql("update venues set is_active=true").update();
        fixture.db.sql("update ticket_categories set status='DISABLED'").update();
        assertTrue(fixture.catalog.find(p,null,fixture.now).isEmpty());
    }

    @Test void rateLimitIgnoresUntrustedForwardingHeaders(){
        when(security.getCurrentUserId()).thenReturn(null);
        for(int i=0;i<15;i++){
            http.addHeader("X-Forwarded-For","192.0.2."+i);
            assertEquals("eventhub",send("Cách đặt vé",null).mode());
        }
        assertEquals("rate_limit",send("Cách đặt vé",null).mode());
        verifyNoInteractions(planner);
    }

    @Test void plannerCannotDiscardExplicitBudget(){
        var plan=ChatPlan.parse(mapper.createObjectNode().put("action","search").put("context","fresh"),0);
        var p=plan.withExplicitLimit("2 vé tổng dưới 500k").apply(Conversation.empty());
        assertEquals(500000,p.path("budget").asLong());
        assertTrue(p.path("strict").asBoolean());
        assertFalse(plan.withExplicitLimit("Giá niêm yết 0 đồng").apply(Conversation.empty()).has("budget"));
    }

    @Test void missingTargetIsClarified(){
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(
                mapper.createObjectNode().put("action","detail").put("context","fresh"));
        var answer=send("Giá vé bao nhiêu?",null);
        assertTrue(answer.cards().isEmpty());
        assertTrue(answer.answer().contains("sự kiện nào"));
    }

    @Test void advisorCanSelectFourthEligibleCardButCannotInventAnother(){
        var db=fixture.db;
        db.sql("update events set status='DRAFT'").update();
        for(long i=3;i<=6;i++){
            var start=LocalDateTime.now(com.eventbooking.service.EventRules.VIETNAM).plusDays(i);
            db.sql("insert into events(id,venue_id,title,start_time,end_time,sale_start_time,sale_end_time,status,category,description) values(?,1,?,?,?,?,?,'PUBLISHED','WORKSHOP',?)")
                .params(i,"Studio "+i,start,start.plusHours(2),start.minusDays(9),start.minusHours(1),"Âm nhạc").update();
            db.sql("insert into ticket_categories values(?,?,'VIP',?,5,5,'AVAILABLE',1)").params(i,i,100000).update();
        }
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(
                mapper.createObjectNode().put("action","search").put("context","fresh").put("ask","advice"));
        when(planner.advise(anyString(),any(),anyList(),anyInt())).thenAnswer(invocation->{
            List<ChatCatalog.Card> cards=invocation.getArgument(2);
            assertEquals(4,cards.size());
            return GeminiPlanner.ground(mapper.readTree("{\"picks\":[{\"id\":6,\"evidence\":\"Âm nhạc\"}]}"),cards,3);
        });
        var result=send("Tư vấn workshop",null);
        assertEquals(6,result.cards().getFirst().id());
        assertEquals(3,result.cards().size());
        assertTrue(result.answer().contains("Âm nhạc"));
    }
    @Test void snapshotEvictionAndLongHistory(){
        when(security.getCurrentUserId()).thenReturn(null);
        String first=send("Cách đặt vé",null).conversationId();
        String id=first;
        for(int i=1;i<=1000;i++){
            // Simulate distinct peers to isolate retention from the per-peer rate limiter.
            http.setRemoteAddr("fixture-"+i);
            String question=i==999?"Xin chào":"Cách đặt vé";
            var reply=send(question,id);
            assertEquals("eventhub",reply.mode());
            id=reply.conversationId();
            assertTrue(EvaluationTest.sessions(controller).size()<=1000);
        }
        var stored=EvaluationTest.sessions(controller);
        assertEquals(1000,stored.size());
        assertFalse(stored.containsKey(first));
        var history=stored.get(id).memory().recent();
        assertEquals(4,history.size());
        assertTrue(history.get(2).contains("Xin chào"));
        assertEquals("expired",send("1",first).mode());
        verifyNoInteractions(planner);
    }

    @Test void liveFollowUpReason(){
        fixture.db.sql("update events set description='Cắm hoa theo cặp trong không gian yên tĩnh, phù hợp hẹn hò' where id=1").update();
        var p=mapper.createObjectNode().put("action","detail").put("preferences","yên tĩnh");
        var answer=ChatAnswers.respond(fixture.catalog.find(p,1L,fixture.now),p,"Vì sao bạn chọn sự kiện đó cho một cặp đôi?","");
        assertTrue(answer.contains("theo cặp") && answer.contains("yên tĩnh"));
    }

    @Test void liveCityChangePreservesActivityAndParty(){
        var day=fixture.now.toLocalDate();
        var initial=ChatIntent.local("Tìm mới workshop vẽ tranh ở Hà Nội ngày 06/01/2027 sau 18h cho 2 người, tổng dưới 450k.",false,day);
        var memory=Conversation.empty().next("tìm",initial,List.of(),null);
        String question="Đổi sang Đà Nẵng ngày 07/01/2027 sau 17h, vẫn vẽ tranh, tổng tối đa 300k.";
        var p=memory.resolve(memory.direct(question,null,day),question,day);
        assertEquals("da nang",p.path("city").asText());
        assertEquals("ve tranh",p.path("activity").asText());
        assertEquals("WORKSHOP",p.path("category").asText());
        assertEquals(2,p.path("quantity").asInt());
        assertEquals(300000,p.path("budget").asInt());
        assertFalse(p.path("strict").asBoolean());
        assertEquals(1021,p.path("startMinute").asInt());
    }

    @Test void liveParkingQuestionWithVenuePlan(){
        fixture.db.sql("update events set start_time='2099-01-01 12:00',end_time='2099-01-01 14:00',sale_end_time='2099-01-01 10:00'").update();
        var sid=send("Tìm concert",null).conversationId();
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(
                mapper.createObjectNode().put("action","search").put("context","update").put("ask","venue"));
        var r=send("Có chỗ gửi xe miễn phí không?",sid);
        assertTrue(r.answer().contains("chưa có thông tin xác nhận") && r.answer().contains("đỗ xe"));
        assertFalse(r.answer().contains("miễn phí"));
    }

    @Test void liveExclusiveHour(){
        var raw=mapper.createObjectNode().put("action","search").put("context","fresh").put("startMinute",1080);
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(raw);
        var r=send("Tìm workshop sau 18h",null);
        var filters=EvaluationTest.sessions(controller).get(r.conversationId()).memory().filters();
        assertEquals(1081,filters.path("startMinute").asInt());
    }
    @Test void offlineFollowUpsFromCooldown(){
        var today=fixture.now.toLocalDate();
        var filters=mapper.createObjectNode().put("action","search").put("category","WORKSHOP")
                .put("quantity",2).put("budget",300000).put("preferences","yên tĩnh");
        var card=fixture.catalog.find(mapper.createObjectNode().put("action","detail"),1L,fixture.now).getFirst();
        var memory=Conversation.empty().next("tìm",filters,List.of(card),null);
        String budget="Giảm ngân sách còn 50k cả nhóm, giữ nguyên các điều kiện khác.";
        var updated=memory.resolve(memory.direct(budget,null,today),budget,today);
        assertEquals("search",updated.path("action").asText());
        assertEquals(50000,updated.path("budget").asInt());
        assertEquals(2,updated.path("quantity").asInt());
        var why=memory.direct("Vì sao bạn chọn sự kiện đó cho một cặp đôi?",null,today);
        assertEquals("detail",why.path("action").asText());
        var cheap=memory.direct("Có cái nào rẻ hơn?",null,today);
        assertEquals("search",cheap.path("action").asText());
        assertTrue(cheap.path("cheapest").asBoolean());
        var unsure=send("Tìm mới ở Hà Nội, thích vẽ màu nước, tư vấn giúp mình nên chọn workshop nào và vì sao?",null);
        assertTrue(unsure.cards().isEmpty());
        assertTrue(unsure.answer().contains("chưa xác định"));
    }
    @Test void resetWithNewQueryMustSearch(){
        var db=fixture.db;
        db.sql("update venues set city='Đà Nẵng'").update();
        db.sql("update events set start_time='2099-01-01 12:00',end_time='2099-01-01 14:00',sale_end_time='2099-01-01 10:00'").update();
        var previous=send("Tìm workshop cho 3 người dưới 50k",null);
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(mapper.createObjectNode()
                .put("action","search").put("context","reset").put("category","CONCERT").put("city","Đà Nẵng").put("quantity",1));
        var r=send("Thôi bỏ hết, tìm đêm nhạc ở Đà Nẵng cho một người.",previous.conversationId());
        assertEquals(1,r.cards().size());
        assertEquals(1,r.cards().getFirst().quotes().getFirst().quantity());
        assertFalse(EvaluationTest.sessions(controller).get(r.conversationId()).memory().filters().has("budget"));
    }

    @Test void invalidPreferencePlanDoesNotSearchForAnAdjective(){
        var q="Gợi ý workshop yên tĩnh để hẹn hò ở Hà Nội, giải thích giúp mình.";
        when(planner.plan(anyString(),any(),anyBoolean(),any())).thenReturn(mapper.createObjectNode()
                .put("action","search").put("context","fresh").put("choice",1).put("delta",2));
        var r=send(q,null);
        assertEquals("local",r.mode());
        assertTrue(r.answer().contains("chưa xác định"));
        assertTrue(EvaluationTest.sessions(controller).get(r.conversationId()).memory().filters().isEmpty());
    }

    @Test void noOpDeltaInKeepDoesNotInvalidateSelection(){
        var raw=mapper.createObjectNode().put("action","detail").put("context","keep").put("choice",1).put("delta",0);
        var plan=ChatPlan.parse(raw,1);
        assertFalse(plan.numbers().containsKey("delta"));
        assertThrows(IllegalArgumentException.class,()->ChatPlan.parse(raw.put("delta",1),1));
    }
}
