package com.eventbooking.chat;

final class ChatMetrics {
    private static final ThreadLocal<ChatMetrics> TURN=ThreadLocal.withInitial(ChatMetrics::new);
    static void begin(){TURN.set(new ChatMetrics());}
    static ChatMetrics current(){return TURN.get();}
    String path="validation",answer="backend";
    int rejected,calls,invalid,errors,timeouts,candidates,sent,input,output,thoughts;
    private java.math.BigDecimal serviceFee;
    java.math.BigDecimal fee(com.eventbooking.service.SystemConfigService config){
        if(serviceFee==null) serviceFee=new java.math.BigDecimal(config.getConfigValue(com.eventbooking.service.impl.SystemConfigServiceImpl.KEY_SERVICE_FEE,"0"));
        return serviceFee;
    }
    long planner,advisor,db;
    final long start=System.nanoTime();
    long elapsed(){return (System.nanoTime()-start)/1000000;}
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(ChatMetrics.class);
    static void finish(){
        var m=current();
        TURN.remove();
        LOG.info("chat path={} answer={} ms={} plannerMs={} advisorMs={} catalogMs={} calls={} input={} output={} thoughts={} invalid={} rejected={} errors={} timeout={} rows={} sent={}",
                m.path,m.answer,m.elapsed(),m.planner/1000000,m.advisor/1000000,m.db/1000000,m.calls,m.input,m.output,m.thoughts,
                m.invalid,m.rejected,m.errors,m.timeouts,m.candidates,m.sent);
    }
}
