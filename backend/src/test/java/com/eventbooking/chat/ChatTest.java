package com.eventbooking.chat;

import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.SystemConfigService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import java.time.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatTest {
    ChatCatalog catalog;
    JdbcClient db;
    LocalDateTime now = LocalDateTime.of(2027,1,1,9,0);
    @BeforeEach void setup(){
        setup(JdbcClient.create(new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1")));
    }

    void setup(JdbcClient client){
        db=client;
        db.sql("create table venues(id bigint,name varchar,address varchar,city varchar,is_active boolean)").update();
        db.sql("insert into venues values(1,'Hall','Q1','Hồ Chí Minh',true)").update();
        db.sql("create table events(id bigint,venue_id bigint,title varchar,start_time timestamp,end_time timestamp,status varchar,short_description varchar,description varchar,category varchar,thumbnail_url varchar,banner_url varchar,image_url varchar)").update();
        db.sql("insert into events(id,venue_id,title,start_time,end_time,status,short_description,category) values(1,1,'Live','2027-01-02 19:00','2027-01-02 22:00','PUBLISHED','','CONCERT'),(2,1,'Secret','2027-01-02 19:00','2027-01-02 22:00','DRAFT','','CONCERT')").update();
        db.sql("alter table events add column sale_start_time timestamp default timestamp '2026-01-01 00:00:00'").update();
        db.sql("alter table events add column sale_end_time timestamp default timestamp '2027-01-02 19:00:00'").update();
        db.sql("create table zones(id bigint,is_active boolean)").update();
        db.sql("insert into zones values(1,true)").update();
        db.sql("create table ticket_categories(id bigint,event_id bigint,name varchar,price decimal,remaining_quantity int,max_per_booking int,status varchar)").update();
        db.sql("insert into ticket_categories values(1,1,'VIP',350000,3,2,'AVAILABLE'),(2,1,'Standard',50000,0,4,'AVAILABLE')").update();
        db.sql("alter table ticket_categories add column zone_id bigint default 1").update();
        var config=mock(SystemConfigService.class);
        when(config.getConfigValue("SERVICE_FEE","0")).thenReturn("10000");
        catalog=new ChatCatalog(db,config);
    }
    @Test void eventCountIsIndependentOfPartySize(){
        var plan=new ObjectMapper().createObjectNode().put("action","search").put("quantity",3);
        var memory=Conversation.empty();
        var p=memory.resolve(plan,"Tìm giúp mình 3 sự kiện sắp tới ở TP.HCM",now.toLocalDate());
        assertEquals(3,p.path("resultCount").asInt());
        assertEquals(1,p.path("quantity").asInt());
        assertEquals(1,catalog.find(p,null,now).size());
        var group=memory.resolve(plan.put("quantity",2),"Tìm 3 sự kiện cho hai người",now.toLocalDate());
        assertEquals(2,group.path("quantity").asInt());
        var next=memory.next("cho hai người",group,java.util.List.of(),null);
        var more=next.resolve(plan.put("followUp",true).put("quantity",1),"Gợi ý thêm một show",now.toLocalDate());
        assertEquals(1,more.path("resultCount").asInt());
        assertEquals(2,more.path("quantity").asInt());
    }
    @Test void casualGroupAndCorrections(){
        var day=now.toLocalDate();
        for(String q:java.util.List.of("tụi mình 2 đứa","hai đứa mình","mình với người yêu"))
            assertEquals(2,ChatIntent.local(q,false,day).path("quantity").asInt());
        assertEquals(3,ChatIntent.local("hai vợ chồng và một bé",false,day).path("quantity").asInt());
        var first=Conversation.empty().direct("doi y roi tim workshop lam gom o ha noi chu nhat nay cho 2 nguoi tong duoi 400k",null,day);
        assertEquals("2027-01-03",first.path("from").asText());
        var memory=Conversation.empty().next("gom",first,java.util.List.of(),null);
        String correction="Khoan, ngày 1/1 là thứ sáu mà? Mình chỉ rảnh chủ nhật, sau 14h thôi.";
        var p=memory.resolve(memory.direct(correction,null,day),correction,day);
        assertEquals(400000,p.path("budget").asInt());
        assertEquals(2,p.path("quantity").asInt());
        assertEquals(841,p.path("startMinute").asInt());
        assertEquals("2027-01-03",p.path("from").asText());
    }
    @Test void flexibleHourOnly(){
        String q="Tìm concert ngày 02/01/2027 sau 19h, gợi ý giờ khác cùng ngày";
        var p=ChatIntent.local(q,false,now.toLocalDate());
        assertTrue(catalog.find(p,null,now).isEmpty());
        assertEquals("đổi khung giờ",catalog.recommend(p,now).alternative());
        p.put("city","Huế");
        assertTrue(catalog.recommend(p,now).cards().isEmpty());
    }
    @Test void search(){
        var p=ChatIntent.local("Nhạc ở TP.HCM cuối tuần này 2 vé dưới 720k",false,now.toLocalDate());
        assertTrue(catalog.find(p,null,now).isEmpty());
        p.put("strict",false);
        var q=catalog.find(p,null,now).getFirst().quotes().getFirst();
        assertEquals(720000,q.total().intValueExact());
        assertEquals("VIP",q.name());
    }
    @Test void privateEvent(){
        assertTrue(catalog.find(ChatIntent.local("giá vé",true,now.toLocalDate()),2L,now).isEmpty());
    }
    @Test void recommendationsRespectSalesWindowAndFreeTicketsHaveNoFee(){
        db.sql("update ticket_categories set price=0 where id=1").update();
        var query=new ObjectMapper().createObjectNode().put("action","search");
        var quote=catalog.find(query,null,now).getFirst().quotes().getFirst();
        assertEquals(0,quote.fees().signum());
        assertEquals(0,quote.total().signum());
        db.sql("update events set sale_end_time=? where id=1").param(now).update();
        assertTrue(catalog.find(query,null,now).isEmpty());
        query.put("action","detail");
        assertEquals("Đã đóng bán",catalog.find(query,1L,now).getFirst().status());
    }
    @Test void limit(){
        var p=ChatIntent.local("3 vé VIP",true,now.toLocalDate());
        assertTrue(catalog.find(p,1L,now).getFirst().quotes().getFirst().reason().contains("2 vé"));
    }
    @Test void noKey(){
        var controller=new ChatController(catalog,new GeminiPlanner(new ObjectMapper(),"",""),new SecurityUtils());
        var reply=controller.chat(new ChatController.Request("Cách đặt vé",null,null),new MockHttpServletRequest());
        assertEquals("eventhub",reply.mode());
        assertEquals("local", controller.chat(new ChatController.Request("Tìm workshop",null,null),new MockHttpServletRequest()).mode());
        assertTrue(reply.answer().contains("Đặt vé ngay"));
    }

    @Test void relaxOnlyOneFilterRespectingBudgetAndLocation(){
        var p=ChatIntent.local("Nhạc Hà Nội 2 vé dưới 800k",false,now.toLocalDate());
        var match=catalog.recommend(p,now);
        assertTrue(match.cards().isEmpty());
        assertTrue(p.has("city"));
        assertTrue(catalog.recommend(p.put("fixedCity",true),now).cards().isEmpty());
        p.remove("fixedCity");
        assertTrue(catalog.recommend(p.put("budget",700000),now).cards().isEmpty());
    }
    @Test void referencesKeepOriginalOrderAndRefreshPage(){
        var memory=Conversation.empty();
        var p=ChatIntent.local("Nhạc ở TP.HCM 2 vé",false,now.toLocalDate());
        var first=catalog.find(p,null,now).getFirst();
        var second=new ChatCatalog.Card(9,"Show B","Q2",now,now.plusDays(2),"","","Hà Nội",null,first.quotes());
        memory=memory.next("Tìm nhạc",p,java.util.List.of(first,second),null);
        var choice=memory.fallback("Cái thứ hai thì sao?",false,now.toLocalDate());
        assertEquals(9L,memory.target(choice,null));
        var detail=memory.resolve(choice,"Cái thứ hai",now.toLocalDate());
        assertEquals(2,detail.path("quantity").asInt());
        memory=memory.next("Cái thứ hai",detail,java.util.List.of(second),null);
        assertEquals(1L,memory.target(choice.put("choice",1),null));
        choice.remove("choice");
        assertEquals(9L,memory.target(choice,null));
        assertEquals(15L,memory.target(choice,15L));
    }
    @Test void keepPartyAndBudgetAcrossWeeks(){
        var p=ChatIntent.local("Workshop 2 vé dưới 500k",false,now.toLocalDate());
        var memory=Conversation.empty().next("Workshop",p,java.util.List.of(),null);
        var follow=memory.fallback("Còn tuần sau thì sao?",false,now.toLocalDate());
        var next=memory.resolve(follow,"Còn tuần sau thì sao?",now.toLocalDate());
        assertEquals("2027-01-04",next.path("from").asText());
        assertEquals("2027-01-10",next.path("to").asText());
        assertEquals("WORKSHOP",next.path("category").asText());
        assertEquals(500000,next.path("budget").asLong());
        assertEquals(2,next.path("quantity").asInt());
    }
    @Test void rejectUnverifiedPricesAndLinks(){
        var reply=new ObjectMapper().createObjectNode();
        assertEquals("",GeminiPlanner.safeText(reply.put("reply","Mua ngay 400.000 đ")));
        assertEquals("",GeminiPlanner.safeText(reply.put("reply","https://example.org")));
        assertEquals("Chào bạn!",GeminiPlanner.safeText(reply.put("reply","Chào bạn!")));
    }
    @Test void fallbackUnderstandsGroup(){
        var memory=Conversation.empty().next("Workshop",ChatIntent.local("Workshop ở TP.HCM tuần này",false,now.toLocalDate()),java.util.List.of(),null);
        String text="Còn Hà Nội thì sao? Đi hai người, tổng dưới 500k";
        var p=memory.resolve(memory.fallback(text,false,now.toLocalDate()),text,now.toLocalDate());
        assertEquals(2,p.path("quantity").asInt());
        assertEquals("ha noi",p.path("city").asText());
        assertEquals(500000,p.path("budget").asInt());
        assertEquals("WORKSHOP",p.path("category").asText());
    }

    @Test void compareThenAddFriend(){
        var p=ChatIntent.local("Nhạc TP.HCM 2 vé dưới 800k",false,now.toLocalDate());
        var first=catalog.find(p,null,now).getFirst();
        var second=new ChatCatalog.Card(9,"B","Q2",now,now.plusDays(2),"","","Hà Nội",null,
                java.util.List.of(new ChatCatalog.Quote("VIP",java.math.BigDecimal.valueOf(150000),
                java.math.BigDecimal.valueOf(20000),2,java.math.BigDecimal.valueOf(320000),5,5,"")));
        var cards=java.util.List.of(first,second);
        var memory=Conversation.empty().next("Tìm nhạc",p,cards,null);
        String q="Cái thứ hai rẻ hơn cái đầu bao nhiêu cho cả hai đứa?";
        var compare=memory.resolve(memory.direct(q,null,now.toLocalDate()),q,now.toLocalDate());
        assertTrue(ChatAnswers.respond(cards,compare,q,"").contains("400.000"));
        memory=memory.next(q,compare,cards,null);
        String follow="Nếu thêm một bạn nữa thì có vượt ngân sách ban đầu không?";
        var plan=memory.direct(follow,null,now.toLocalDate());
        assertEquals(9L,memory.target(plan,null));
        var updated=memory.resolve(plan,follow,now.toLocalDate());
        assertEquals(3,updated.path("quantity").asInt());
        assertEquals(800000,updated.path("budget").asInt());
    }

    @Test void localAlternativesAndExplicitCityOptIn(){
        var p=ChatIntent.local("Workshop Hà Nội tuần này",false,now.toLocalDate());
        assertTrue(catalog.recommend(p,now).cards().isEmpty());
        var memory=Conversation.empty().next("Workshop",p,java.util.List.of(),null);
        String msg="Xem ở thành phố khác";
        var next=memory.resolve(memory.direct(msg,null,now.toLocalDate()),msg,now.toLocalDate());
        assertFalse(next.has("city"));
        assertEquals("WORKSHOP",next.path("category").asText());
        assertTrue(catalog.recommend(next,now).cards().isEmpty());
        var consent=memory.next(msg,next,java.util.List.of(),null);
        String change="Thể loại nào cũng được";
        var allowed=consent.resolve(consent.direct(change,null,now.toLocalDate()),change,now.toLocalDate());
        assertFalse(allowed.has("category"));
        assertEquals(1,catalog.recommend(allowed,now).cards().size());
    }

    @Test void policyQuestionsAreNotPriceRequests(){
        var p=ChatIntent.local("Giá vé",true,now.toLocalDate());
        var cards=catalog.find(p,1L,now);
        assertTrue(ChatAnswers.respond(cards,p,"Mấy tuổi thì được tham gia?","").contains("độ tuổi"));
        assertTrue(ChatAnswers.respond(cards,p,"Có giảm giá cho sinh viên không?","").contains("ưu đãi"));
        assertTrue(ChatAnswers.respond(cards,p,"Có chỗ gửi xe không?","").contains("đỗ xe"));
    }

    private ChatCatalog.Card sample(long id, int day, long price){
        var unit=java.math.BigDecimal.valueOf(price);
        var fees=java.math.BigDecimal.valueOf(10000);
        return new ChatCatalog.Card(id,"Show "+id,"Hall",now.plusDays(day),now.plusDays(day).plusHours(2),
                "","Lịch chỉ minh họa. Vé và giao dịch chỉ là mô phỏng, không có giá trị tham dự.","Huế",null,
                java.util.List.of(new ChatCatalog.Quote("Demo",unit,fees,1,unit.add(fees),20,10,"")));
    }
    @Test void compareExplicitPairAndDates(){
        var cards=java.util.List.of(sample(1,0,650000),sample(2,2,0),sample(3,3,0));
        var p=new ObjectMapper().createObjectNode().put("action","compare");
        assertTrue(ChatAnswers.respond(cards,p,"Cái thứ ba rẻ hơn cái đầu bao nhiêu?","").contains("650.000"));
        assertTrue(ChatAnswers.respond(cards,p,"So sánh giá số 2 và số 3","").contains("cùng giá"));
        var schedule=ChatAnswers.respond(cards.subList(0,2),p,"Hai cái khác nhau ở điểm nào ngoài giá? Mình chỉ rảnh chủ nhật thôi.","");
        assertTrue(schedule.contains("Chủ nhật") && schedule.contains("gợi ý số 2") && !schedule.contains("₫"));
    }
    @Test void hardLimitsAreRespected(){
        var memory=Conversation.empty();
        String q="Mình ở TP.HCM, chỉ muốn đi workshop ở đây tuần này thôi. Nếu không có thì báo mình nhé, đừng gợi ý ngày khác.";
        var p=memory.resolve(memory.direct(q,1L,now.toLocalDate()),q,now.toLocalDate());
        assertTrue(p.path("exactOnly").asBoolean());
        assertTrue(catalog.recommend(p,now).cards().isEmpty());
        assertFalse(ChatAnswers.respond(java.util.List.of(),p,q,"").contains("thử"));
    }
    @Test void unavailableModelDoesNotQuoteOldEvent(){
        var memory=Conversation.empty().next("Chọn",new ObjectMapper().createObjectNode().put("quantity",5),
                java.util.List.of(sample(1,0,10000)),1L);
        String q="Mình đổi ý, giờ chỉ muốn tìm concert ở Huế ngày 31/12/2026 cho hai người, tầm 200k thôi.";
        var p=memory.resolve(memory.fallback(q,true,now.toLocalDate()),q,now.toLocalDate());
        assertEquals("search",p.path("action").asText());
        assertEquals("Huế",p.path("city").asText());
        assertEquals("2026-12-31",p.path("from").asText());
        assertEquals("CONCERT",p.path("category").asText());
        assertEquals(2,p.path("quantity").asInt());
        assertEquals("clarifySearch",memory.fallback("Mình đổi ý, muốn đi Đà Lạt",true,now.toLocalDate()).path("action").asText());
    }
    @Test void distinguishFreeTicketAndBudget(){
        db.sql("update ticket_categories set price=0 where id=1").update();
        var c=catalog.find(ChatIntent.local("Giá vé",true,now.toLocalDate()),1L,now).getFirst();
        c=new ChatCatalog.Card(c.id(),c.title(),c.venue(),c.start(),c.end(),c.status(),
                "Lịch chỉ để demo, vé không có giá trị tham dự.",c.city(),c.image(),c.quotes());
        var m=Conversation.empty().next("Huế",new ObjectMapper().createObjectNode().put("budget",200000),java.util.List.of(c),null);
        String q="Vé 0 đồng thì sao mình vẫn phải trả tiền?";
        var p=m.resolve(m.direct(q,null,now.toLocalDate()),q,now.toLocalDate());
        assertEquals(200000,p.path("budget").asInt());
        assertTrue(ChatAnswers.respond(java.util.List.of(c),p,q,"").contains("vé miễn phí"));
        assertTrue(ChatAnswers.respond(java.util.List.of(c),p,"Lịch này có thật không, có check-in được không?","").contains("Không thể"));
        String address=ChatAnswers.respond(java.util.List.of(c),p,"Bớt 1 bạn, đến đâu, mấy giờ kết thúc?","");
        assertTrue(address.contains("Hall") && address.contains("22:00"));
    }

    @Test void namedWorkshopsKeepTheirActivityAndOnlyCompareOnRequest(){
        LocalDate candleDay=LocalDate.now(com.eventbooking.service.EventRules.VIETNAM).plusDays(4);
        addWorkshop(101,"Workshop làm nến tại The Chill Aroma",candleDay,250000);
        addWorkshop(102,"Trải nghiệm làm gốm tại Bát Tràng",candleDay.plusDays(4),150000);
        addWorkshop(103,"Workshop vẽ tranh",candleDay,100000);
        var planner=mock(GeminiPlanner.class);
        var controller=new ChatController(catalog,planner,new SecurityUtils());
        var http=new MockHttpServletRequest();
        var first=controller.chat(new ChatController.Request("Có workshop làm nến nào không?",null,null),http);
        assertEquals(java.util.List.of(101L),first.cards().stream().map(ChatCatalog.Card::id).toList());
        assertFalse(first.answer().contains("làm gốm"));
        var group=controller.chat(new ChatController.Request("2 người hết bao nhiêu cả phí?",first.conversationId(),null),http);
        assertEquals(java.util.List.of(101L),group.cards().stream().map(ChatCatalog.Card::id).toList());
        assertTrue(group.answer().contains("520.000"));
        assertFalse(group.answer().contains("tiết kiệm"));
        var compared=controller.chat(new ChatController.Request("So với làm gốm thì sao?",first.conversationId(),null),http);
        assertEquals(java.util.List.of(101L,102L),compared.cards().stream().map(ChatCatalog.Card::id).toList());
        assertTrue(compared.answer().contains("200.000") && compared.answer().contains("320.000"));

        String date=candleDay.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM"));
        String question="Tôi muốn làm nến thơm tại Hà Nội ngày "+date+", tổng tiền 2 vé là bao nhiêu?";
        var quote=controller.chat(new ChatController.Request(question,null,null),http);
        assertEquals(candleDay,quote.cards().getFirst().start().toLocalDate());
        assertEquals(520000,quote.cards().getFirst().quotes().getFirst().total().intValueExact());
        assertTrue(quote.answer().contains("2 × 250.000") && quote.answer().contains("2 × 10.000")
                && quote.answer().contains("520.000"));
        var single=controller.chat(new ChatController.Request("Đổi thành một người thì sao?",quote.conversationId(),null),http);
        assertTrue(single.answer().contains("260.000"));
        assertEquals(260000,single.cards().getFirst().quotes().getFirst().total().intValueExact());
        verify(planner,atLeastOnce()).plan(anyString(),any(),anyBoolean(),any());
    }

    private void addWorkshop(long id,String title,LocalDate day,int price){
        db.sql("update venues set city='Hà Nội' where id=1").update();
        db.sql("""
                insert into events(id,venue_id,title,start_time,end_time,sale_end_time,status,category)
                values(?,1,?,?,?,?,'PUBLISHED','WORKSHOP')
                """).params(id,title,day.atTime(18,0),day.atTime(20,0),day.atTime(17,0)).update();
        db.sql("""
                insert into ticket_categories(id,event_id,name,price,remaining_quantity,max_per_booking,status)
                values(?,?,'Vé trải nghiệm',?,5,5,'AVAILABLE')
                """).params(id,id,price).update();
    }
    @Test void fullEventDescriptionAndPaymentHelp(){
        catalog.db().sql("update events set description='Lịch minh họa. Vé không có giá trị tham dự.' where id=1").update();
        var p=ChatIntent.local("Giá vé",true,now.toLocalDate());
        assertTrue(ChatAnswers.respond(catalog.find(p,1L,now),p,"Có thật không?","").contains("Không thể"));
        var controller=new ChatController(catalog,new GeminiPlanner(new ObjectMapper(),"",""),new SecurityUtils());
        var reply=controller.chat(new ChatController.Request("Bị trừ tiền trên ZaloPay, có nên thanh toán lại?",null,1L),new MockHttpServletRequest());
        assertTrue(reply.answer().startsWith("Bạn đừng thanh toán lại"));
    }
    @Test void vietnameseMoneyAndPerPerson(){
        var day=now.toLocalDate();
        assertEquals(1500000,ChatIntent.local("Cả nhóm 1,5 triệu",false,day).path("budget").asLong());
        assertEquals(400000,ChatIntent.local("400.000 đồng",false,day).path("budget").asLong());
        var p=ChatIntent.local("2 vé, 360k/người",false,day);
        assertTrue(p.path("perTicket").asBoolean());
        assertEquals(1,catalog.find(p,null,now).size());
        assertTrue(catalog.find(p.put("strict",true),null,now).isEmpty());
    }

    @Test void switchingSlotsDoesNotAddAnotherGuest(){
        var date=now.toLocalDate();
        var cards=java.util.List.of(sample(102,0,180000),sample(31,2,150000));
        var filters=ChatIntent.local("Workshop làm gốm ở Hà Nội cho 2 người, cả nhóm 400k",false,date);
        var memory=Conversation.empty().next("tìm workshop",filters,cards,null);
        String question="Suất cuối cùng ở đâu, mấy giờ?";
        var last=memory.direct(question,null,date);
        assertEquals(31L,memory.target(last,null));
        memory=memory.next(question,memory.resolve(last,question,date),cards.subList(1,2),null);
        question="Thêm một bạn nữa thì sao?";
        var updated=memory.resolve(memory.direct(question,null,date),question,date);
        assertEquals(3,updated.path("quantity").asInt());
        memory=memory.next(question,updated,cards.subList(1,2),null);
        for(String q:java.util.List.of("Vậy còn suất đầu tiên?","1","Suất ngày 01/01/2027","Suất 1/1","Mục số 1")){
            var plan=memory.direct(q,null,date);
            assertEquals(102L,memory.target(plan,null));
            var detail=memory.resolve(plan,q,date);
            assertEquals(3,detail.path("quantity").asInt());
            assertEquals(400000,detail.path("budget").asInt());
        }
        assertEquals(3,memory.resolve(last.put("quantity",4),"Suất cuối cùng?",date).path("quantity").asInt());
    }

    @Test void compareEvenWithoutPriceKeyword(){
        var cards=java.util.List.of(sample(102,0,180000),sample(31,2,150000));
        var p=new ObjectMapper().createObjectNode().put("action","compare").put("budget",150000);
        String answer=ChatAnswers.respond(cards,p,"So sánh hai suất giúp mình","");
        assertTrue(answer.contains("30.000") && answer.contains("160.000") && answer.contains("190.000"));
        assertTrue(answer.contains("vượt 10.000") && answer.contains("vượt 40.000"));
        assertTrue(ChatAnswers.respond(cards,p,"Suất nào sớm hơn?","").contains("số 1 bắt đầu sớm nhất"));
    }

    @Test void noKeyConversationAgainstLiveInventory(){
        var db=catalog.db();
        db.sql("update events set start_time='2099-01-01 12:00',end_time='2099-01-01 14:00' where id=1").update();
        db.sql("insert into events(id,venue_id,title,start_time,end_time,status,short_description,category) values(3,1,'Festival','2099-01-02 18:00','2099-01-02 20:00','PUBLISHED','','CONCERT')").update();
        db.sql("update events set sale_end_time=start_time where id in (1,3)").update();
        db.sql("insert into ticket_categories(id,event_id,name,price,remaining_quantity,max_per_booking,status) values(3,3,'Standard',150000,5,5,'AVAILABLE')").update();
        var controller=new ChatController(catalog,new GeminiPlanner(new ObjectMapper(),"",""),new SecurityUtils());
        var http=new MockHttpServletRequest();
        var first=controller.chat(new ChatController.Request("Tìm nhạc ở SG 2 người tổng 800.000 đồng",null,null),http);
        assertEquals(2,first.cards().size());
        var sid=first.conversationId();
        var unclear=controller.chat(new ChatController.Request("Mấy giờ?",sid,null),http);
        assertEquals(2,unclear.suggestions().size());
        var time=controller.chat(new ChatController.Request(unclear.suggestions().getFirst(),sid,null),http);
        assertTrue(time.answer().contains("12:00"));
        var pick=controller.chat(new ChatController.Request("Suất cuối cùng?",sid,null),http);
        assertEquals(3,pick.cards().getFirst().id());
        db.sql("update ticket_categories set remaining_quantity=2 where id=3").update();
        var more=controller.chat(new ChatController.Request("Thêm một bạn nữa",sid,null),http);
        assertTrue(more.answer().contains("Không đủ vé"));
        var invalid=controller.chat(new ChatController.Request("Suất số 5",sid,null),http);
        assertTrue(invalid.cards().isEmpty());
        var previous=controller.chat(new ChatController.Request("Suất đầu tiên",sid,null),http);
        assertEquals(3,previous.cards().getFirst().quotes().getFirst().quantity());
        assertTrue(previous.answer().contains("giới hạn"));
    }
}
