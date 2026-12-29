package com.eventbooking.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

// Explicit opt-in only. No application startup, real catalog, or production credentials.
class ProviderProbe {
    @Test void sample() {
        var mapper=new ObjectMapper();
        var planner=new GeminiPlanner(mapper,System.getenv("GEMINI_API_KEY"),System.getenv("GEMINI_MODEL"));
        var today=LocalDate.now(com.eventbooking.service.EventRules.VIETNAM);
        String question="Tìm workshop làm bánh ở Hà Nội cho 2 người tổng dưới 500k";
        var first=planner.plan(question,today,false,Conversation.empty().context());
        assertNotNull(first);
        first.fields().forEachRemaining(e->System.out.println("Planner field "+e.getKey()+" "+e.getValue().getNodeType()+" blank="+e.getValue().asText().isBlank()));
        ChatMetrics.finish();
        var p=ChatPlan.parse(first,0).withExplicitLimit(question).apply(Conversation.empty());
        assertEquals("search",p.path("action").asText());
        assertEquals(2,p.path("quantity").asInt());
        assertEquals(500000,p.path("budget").asInt());
        assertTrue(p.path("strict").asBoolean());
        assertEquals("ha noi",ChatCatalog.cityName(p.path("city").asText()));
        assertTrue(p.path("activity").asText().contains("bánh"));
        var fixture=new ChatTest();
        fixture.setup();
        fixture.db.sql("update events set description='Hòa nhạc thính phòng'").update();
        var cards=fixture.catalog.find(mapper.createObjectNode().put("action","search"),null,fixture.now);
        assertNotNull(planner.advise("Mình thích nhạc thính phòng",mapper.createObjectNode(),cards,1));
        ChatMetrics.finish();
    }
}
