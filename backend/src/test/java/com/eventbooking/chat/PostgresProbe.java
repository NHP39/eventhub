package com.eventbooking.chat;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

// Explicit local integration probe against an isolated disposable PostgreSQL cluster.
class PostgresProbe {
    @Test void inventory(){
        var ds=new SingleConnectionDataSource("jdbc:postgresql://127.0.0.1:55489/postgres","chat_fixture","",true);
        try{
            ds.setAutoCommit(false);
            var db=JdbcClient.create(ds);
            String schema="test_"+UUID.randomUUID().toString().replace("-","");
            db.sql("create schema "+schema).update();
            db.sql("set local search_path to "+schema).update();
            var fixture=new ChatTest();
            fixture.setup(db);
            fixture.search();
            fixture.privateEvent();
            fixture.limit();
            fixture.vietnameseMoneyAndPerPerson();
            fixture.recommendationsRespectSalesWindowAndFreeTicketsHaveNoFee();
            assertTrue(fixture.catalog.find(ChatIntent.local("Tìm concert",false,fixture.now.toLocalDate()),null,fixture.now).isEmpty());
        } finally { ds.destroy(); }
    }
}
