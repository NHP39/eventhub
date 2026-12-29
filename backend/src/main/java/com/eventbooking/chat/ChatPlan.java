package com.eventbooking.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import java.time.LocalDate;
import java.util.*;

/** Sparse, strictly typed model output. Only clear removes a previous constraint. */
record ChatPlan(Action action, Context context, Map<String,String> terms, Map<String,Long> numbers,
                Map<String,Boolean> flags, Set<String> clear) {
    enum Action { search,detail,compare,social,book,pay,cancel,qr,favorite,password,register,order,help,clarify,charged,fees,checkin }
    enum Context { fresh,update,keep,reset }
    enum Sort { relevance,cheapest,earliest }
    static final Set<String> TERMS=Set.of("category","activity","keyword","city","venue","tier","from","to",
            "preferences","purpose","sort","ask","compareActivity");
    static final Set<String> FLAGS=Set.of("strict","perTicket","fixedDate","fixedCity","fixedCategory","exactOnly","flexHour");
    static final Map<String,Long> MAX=Map.of("quantity",10000L,"delta",10000L,"choice",3L,"resultCount",3L,
            "budget",999999999999999L,"startMinute",1439L,"endMinute",1439L);
    static final Set<String> REMOVABLE=Set.of("category","activity","keyword","city","venue","tier","date","time","preferences","purpose","budget","sort");
    static Map<String,Object> schema(){
        var props=new LinkedHashMap<String,Object>();
        props.put("action",Map.of("type","STRING","enum",Action.values()));
        props.put("context",Map.of("type","STRING","enum",Context.values()));
        props.put("clear",Map.of("type","ARRAY","items",Map.of("type","STRING","enum",REMOVABLE)));
        TERMS.forEach(k->props.put(k,Map.of("type","STRING")));
        FLAGS.forEach(k->props.put(k,Map.of("type","BOOLEAN")));
        MAX.keySet().forEach(k->props.put(k,Map.of("type","INTEGER")));
        props.put("activity",Map.of("type","STRING","description","Hoạt động bắt buộc sau workshop, giữ cụm động từ, bỏ tên thành phố"));
        props.put("venue",Map.of("type","STRING","description","Chỉ tên cơ sở cụ thể, không phải thành phố, không gửi nếu chưa biết"));
        props.put("budget",Map.of("type","INTEGER","description","Ngân sách quy đổi thành số nguyên VND"));
        var order=new LinkedHashSet<>(List.of("action","context","category","activity","city","quantity","budget","strict","perTicket"));
        order.addAll(props.keySet());
        return Map.of("type","OBJECT","properties",props,"propertyOrdering",order,"required",List.of("action","context"));
    }

    static ChatPlan parse(JsonNode raw,int shown){
        if(raw==null || !raw.isObject()) throw new IllegalArgumentException();
        Action action=Action.valueOf(raw.path("action").asText(""));
        Context context=Context.valueOf(raw.path("context").asText(""));
        var terms=new HashMap<String,String>();
        var nums=new HashMap<String,Long>();
        var flags=new HashMap<String,Boolean>();
        var clear=new HashSet<String>();
        raw.fields().forEachRemaining(entry->{
            String k=entry.getKey();
            JsonNode v=entry.getValue();
            if(k.equals("action")||k.equals("context")) return;
            if(k.equals("clear") && v.isArray() && v.size()<=REMOVABLE.size()){
                for(var field:v) {
                    if(!REMOVABLE.contains(field.asText())) throw new IllegalArgumentException();
                    clear.add(field.asText());
                }
            } else if(TERMS.contains(k) && v.isTextual() && !v.asText().isBlank() && v.asText().length()<=96
                    && !v.asText().matches("(?is).*(;|--|/\\*|https?:|@|\\p{Cntrl}|\\b(select|drop|insert|update|delete|alter|union)\\b).*")){
                terms.put(k,v.asText().strip());
            } else if(FLAGS.contains(k) && v.isBoolean()) flags.put(k,v.booleanValue());
            else if(MAX.containsKey(k) && v.isIntegralNumber() && v.canConvertToLong()){
                long n=v.longValue();
                long min=k.equals("delta")?-10000:Set.of("budget","startMinute","endMinute").contains(k)?0:1;
                if(n<min || n>MAX.get(k) || k.equals("choice") && n>shown) throw new IllegalArgumentException();
                // A zero change in a keep response carries no update. Fresh still requires an absolute count.
                if(k.equals("delta") && n==0 && context==Context.keep) return;
                nums.put(k,n);
            } else throw new IllegalArgumentException();
        });
        Sort.valueOf(terms.getOrDefault("sort","relevance"));
        if(!Set.of("CONCERT","THEATER","MUSICAL","FESTIVAL","CONFERENCE","SPORTS","WORKSHOP","OTHER")
                .contains(terms.getOrDefault("category","OTHER"))
                || !terms.getOrDefault("ask","info").matches("(price|time|venue|stock|advice|info|policy)(,(price|time|venue|stock|advice|info|policy))*")
                || nums.containsKey("delta") && (nums.containsKey("quantity") || context!=Context.update)
                || nums.containsKey("choice") && (context==Context.fresh || action!=Action.compare && action!=Action.detail)
                || context==Context.keep && (!clear.isEmpty() || !flags.isEmpty() || nums.keySet().stream().anyMatch(k->!k.equals("choice"))
                    || terms.keySet().stream().anyMatch(k->!k.equals("ask")))
                || nums.getOrDefault("startMinute",0L)>nums.getOrDefault("endMinute",1439L))
            throw new IllegalArgumentException();
        var from=LocalDate.parse(terms.getOrDefault("from","1900-01-01"));
        var to=LocalDate.parse(terms.getOrDefault("to","9999-12-31"));
        if(from.isAfter(to) || from.getYear()<1900 || to.getYear()>9999) throw new IllegalArgumentException();
        return new ChatPlan(action,context,Map.copyOf(terms),Map.copyOf(nums),Map.copyOf(flags),Set.copyOf(clear));
    }

    // One explicit monetary limit is authoritative. Never infer a budget from a listed price.
    ChatPlan withExplicitLimit(String message){
        if(ChatIntent.multipleAmounts(message) || action!=Action.search || context==Context.keep || context==Context.reset) return this;
        String text=ChatController.fold(message);
        var party=java.util.regex.Pattern.compile("\\bcho\\s+([1-9]\\d{0,3})\\s+(?:nguoi|ve)\\b").matcher(text);
        var values=new HashMap<>(numbers);
        if(party.find() && !numbers.containsKey("delta")){
            long count=Long.parseLong(party.group(1));
            if(!party.find()) values.put("quantity",count);
        }
        var checked=new ChatPlan(action,context,terms,Map.copyOf(values),flags,clear);
        if(!text.matches(".*\\b(duoi|nho hon|toi da|khong qua|ngan sach|tong|moi nguoi)\\b.*")
                || text.contains("khong gioi han") || text.contains("gia niem yet")) return checked;
        var explicit=JsonNodeFactory.instance.objectNode();
        ChatIntent.parseBudget(explicit,message);
        if(!explicit.has("budget")) return checked;
        var switches=new HashMap<>(flags);
        if(values.containsKey("budget") && values.get("budget")!=explicit.path("budget").asLong())
            throw new IllegalArgumentException();
        values.put("budget",explicit.path("budget").asLong());
        if(explicit.path("strict").asBoolean()) switches.put("strict",true);
        else if(text.contains("toi da") || text.contains("khong qua")) switches.put("strict",false);
        if(text.contains("ca nhom")) switches.put("perTicket",false);
        else if(explicit.path("perTicket").asBoolean()) switches.put("perTicket",true);
        return new ChatPlan(action,context,terms,Map.copyOf(values),Map.copyOf(switches),clear);
    }

    ObjectNode apply(Conversation memory){
        boolean keep=context==Context.update || context==Context.keep;
        var p=keep?memory.filters().deepCopy():JsonNodeFactory.instance.objectNode();
        p.remove(List.of("choice","selected","askedHour","askedCity","askedBudget","resultCount","ask","compareActivity","pending"));
        var remove=new HashSet<>(clear);
        if(terms.containsKey("from")||terms.containsKey("to")) remove.add("date");
        if(numbers.containsKey("startMinute")||numbers.containsKey("endMinute")) remove.add("time");
        if(numbers.containsKey("budget")){
            p.remove("strict");
            if(!keep) p.remove("perTicket");
        }

        if(terms.containsKey("city")) p.remove("fixedCity");
        if(terms.containsKey("category")) p.remove("fixedCategory");
        for(String key:remove) switch(key){
            case "city" -> p.remove(List.of("city","fixedCity"));
            case "category" -> p.remove(List.of("category","fixedCategory"));
            case "date" -> p.remove(List.of("from","to","fixedDate"));
            case "time" -> p.remove(List.of("hour","startMinute","endMinute","flexHour"));
            case "budget" -> p.remove(List.of("budget","strict","perTicket"));
            case "sort" -> p.remove(List.of("sort","cheapest"));
            default -> p.remove(key);
        }
        terms.forEach(p::put);
        flags.forEach(p::put);
        numbers.forEach((k,n)->{if(!k.equals("delta")) p.put(k,n.longValue());});
        if(numbers.containsKey("delta")) p.put("quantity",p.path("quantity").asLong(1)+numbers.get("delta"));
        if(terms.containsKey("sort")) p.put("cheapest",terms.get("sort").equals("cheapest"));
        if(action==Action.compare && numbers.containsKey("choice")) p.set("selected",p.get("choice"));
        return p.put("action",action.name()).put("followUp",keep);
    }
}
