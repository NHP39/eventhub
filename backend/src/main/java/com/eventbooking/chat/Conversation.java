package com.eventbooking.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

record Conversation(ObjectNode filters, List<Ref> shown, Ref focus, List<String> recent, Long page, ObjectNode applied, List<Ref> compared) {
    record Ref(long id,String title,LocalDate day) {}
    static final List<String> FIELDS=List.of("keyword","activity","category","city","tier","from","to","hour","startMinute","flexHour",
            "sort","budget","quantity","strict","perTicket","cheapest","fixedCity","fixedDate","fixedCategory","exactOnly");

    static Conversation empty(){
        return new Conversation(JsonNodeFactory.instance.objectNode(),List.of(),null,List.of(),null,JsonNodeFactory.instance.objectNode(),List.of());
    }

    ObjectNode context(){
        var ctx=JsonNodeFactory.instance.objectNode();
        ctx.set("filters",filters);
        if(!applied.equals(filters)) ctx.set("applied",applied);
        var pair=ctx.putArray("compared");
        compared.forEach(ref->pair.add(ref.title()));
        var names=ctx.putArray("shown");
        shown.forEach(ref->names.add(ref.title()+" ("+ref.day()+")"));
        if(focus!=null) ctx.put("focus",focus.title());
        var turns=ctx.putArray("recent");
        recent.forEach(turns::add);
        return ctx;
    }

    Conversation next(String message,ObjectNode p,List<ChatCatalog.Card> cards,Long eventPage){
        return next(message,p,cards,eventPage,p);
    }

    Conversation answered(String message,String answer){
        var history=new ArrayList<>(recent);
        history.add("Q "+message.substring(0,Math.min(180,message.length()))+" A "+answer.substring(0,Math.min(200,answer.length())));
        if(history.size()>4) history.removeFirst();
        return new Conversation(filters,shown,focus,List.copyOf(history),page,applied,compared);
    }

    Conversation next(String message,ObjectNode p,List<ChatCatalog.Card> cards,Long eventPage,ObjectNode actual){
        var refs=cards.stream().map(c->new Ref(c.id(),c.title(),c.start().toLocalDate())).toList();
        boolean detail=p.path("action").asText().equals("detail");
        boolean keep=detail && !shown.isEmpty() && refs.size()==1 &&
                shown.stream().anyMatch(r->r.id()==refs.getFirst().id());
        int choice=p.path("selected").asInt();
        Ref selected=refs.size()==1?refs.getFirst():null;
        if(p.path("action").asText().equals("compare")){
            if(choice>0 && choice<=refs.size()) selected=refs.get(choice-1);
            else selected=refs.stream().filter(r->r.equals(focus)).findFirst().orElse(null);
        }
        boolean comparison=p.path("action").asText().equals("compare");
        if(p.path("action").asText().equals("clarify")) {
            p.put("pending","budgetScope");
            return new Conversation(p,shown,focus,recent,eventPage,actual,compared);
        }
        return new Conversation(p,keep?shown:refs,selected,recent,eventPage,actual,comparison?refs:keep?compared:List.of());
    }

    Long target(JsonNode p,Long eventPage){
        int choice=p.path("choice").asInt();
        if(choice!=0) return choice>0 && choice<=shown.size()?shown.get(choice-1).id():null;
        if(!p.path("keyword").asText("").isBlank() && !p.path("followUp").asBoolean()) return null;
        if(eventPage!=null && (!Objects.equals(page,eventPage)||!p.path("followUp").asBoolean())) return eventPage;
        if(focus==null) return eventPage;
        return focus.id();
    }

    ObjectNode resolve(JsonNode plan,String message,LocalDate today) {
        String action=plan.path("action").asText();
        String t=ChatController.fold(message);
        boolean follow=plan.path("followUp").asBoolean()||plan.hasNonNull("choice")||
                action.equals("compare")||t.matches("^(con |the |vay |neu |doi sang |chi o |ca nhom|moi nguoi).*");
        if(ChatIntent.shift(t)) follow=false;
        var p=follow?filters.deepCopy():JsonNodeFactory.instance.objectNode();
        p.remove(List.of("choice","selected","askedCity","askedHour","askedBudget","ask","pending","compareActivity"));
        if(action.equals("compare") && plan.hasNonNull("choice")) p.put("selected",plan.path("choice").asInt());
        if(plan.has("hour") || ChatIntent.flexibleHour(t)) p.remove(List.of("hour","startMinute","endMinute","flexHour"));
        if(plan.has("from")||plan.has("to")) p.remove(List.of("from","to","fixedDate"));
        if(plan.has("category") && !plan.get("category").equals(filters.get("category"))){
            p.remove(List.of("keyword","activity","tier","fixedCategory"));
        }
        if(plan.hasNonNull("activity") && !plan.get("activity").equals(filters.get("activity")))
            p.remove(List.of("keyword","tier"));
        if(plan.has("keyword") && !plan.get("keyword").equals(filters.get("keyword"))) p.remove("tier");
        if(plan.has("budget")) p.remove(List.of("perTicket","strict"));
        if(plan.has("city")) p.remove("fixedCity");
        for(String key:FIELDS){
            if(!plan.has(key)) continue;
            var value=plan.get(key);
            if(value.isNull()||value.asText().isBlank()) p.remove(key);
            else if(value.isValueNode() && value.asText().length()<100) p.set(key,value);
        }
        if(t.contains("tuan nay")||t.contains("tuan sau")){
            LocalDate sunday=today.plusDays(7-today.getDayOfWeek().getValue()+(t.contains("tuan sau")?7:0));
            p.put("from",sunday.minusDays(t.contains("cuoi tuan")?1:6).toString()).put("to",sunday.toString());
        }
        if(t.matches(".*(chi o |chi tim o |khong doi thanh pho|khong di xa).*")) p.put("fixedCity",true);
        if(t.matches(".*(thanh pho khac|bat ky thanh pho|o dau cung duoc).*") && !t.contains("khong")) p.remove(List.of("city","fixedCity"));
        if(follow && filters.has("quantity") && plan.has("quantity") && !ChatIntent.local(message,false,today).has("quantity")
                && !CHANGE.matcher(t).find() && !plan.path("partyChanged").asBoolean())
            p.set("quantity",filters.get("quantity"));
        if(t.contains("ca nhom")) p.put("perTicket",false);
        if(t.equals("moi nguoi")) p.put("perTicket",true);
        if(t.contains("moi ngay")||t.contains("ngay nao cung duoc")) p.remove(List.of("from","to","fixedDate"));
        if(ChatIntent.flexibleHour(t) && !plan.has("startMinute")) p.remove(List.of("hour","startMinute","endMinute"));
        if(t.contains("the loai nao cung duoc")) p.remove(List.of("category","fixedCategory"));
        if(t.contains("khong gioi han ngan sach") || plan.has("budget") && plan.get("budget").isNull()) p.remove(List.of("budget","strict","perTicket"));
        p.remove("resultCount");
        var requested=RESULT_COUNT.matcher(t);
        if(action.equals("search") && requested.find()){
            String count=requested.group(1);
            p.put("resultCount",Character.isDigit(count.charAt(0))?Math.min(3,Integer.parseInt(count)):NUMBERS.indexOf(count));
            if(!t.matches(".*\\b(nguoi|ve|dua|khach|cap doi|hen ho|nhom|ban minh|ban be)\\b.*"))
                p.put("quantity",follow?filters.path("quantity").asInt(1):1);
        }
        if(action.equals("search")){
            ChatIntent.schedule(p,t,today);
            if(ChatIntent.flexibleHour(t)) p.remove("exactOnly");
        }
        ChatIntent.constraints(p,t);
        return p.put("action",action);
    }

    private static final Pattern RESULT_COUNT=Pattern.compile(
            "(?<!thu )(?<![/.-])\\b([1-9]\\d?|mot|hai|ba)\\s+(?:su kien|show|lua chon|workshop|concert)\\b");
    private static final Pattern CHANGE=Pattern.compile(
            "\\b(them|tang them|bot|giam|rut)\\s+(?:(\\d{1,4}|mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi)\\s+)?(?:thang |co |dua )?(?:nguoi|ban|ve|dua|khach)\\b");
    static final List<String> NUMBERS=List.of("khong","mot","hai","ba","bon","nam","sau","bay","tam","chin","muoi");

    // These requests have a single interpretation given the current list or page.
    ObjectNode direct(String message,Long eventPage,LocalDate today){
        var p=fallback(message,eventPage!=null,today);
        return direct(message,eventPage,today,p);
    }

    ObjectNode direct(String message,Long eventPage,LocalDate today,ObjectNode p){
        String t=ChatController.fold(message).replaceAll("\\s+"," ");
        if(Set.of("invalidDate","clarifySearch").contains(p.path("action").asText())) return p;
        if(t.matches("(vi sao|tai sao).*(chon|goi y).*su kien do.*")){
            if(shown.isEmpty() && eventPage==null) return p.put("action","clarifySearch");
            p.remove("quantity");
            if(focus!=null) return p.put("action","detail").put("followUp",true);
            if(filters.has("preferences") || filters.has("purpose"))
                return p.put("action","detail").put("followUp",true).put("choice",1);
            return p.put("action","chooseEvent");
        }
        if(!filters.isEmpty() && t.contains("cai nao re hon") && !t.contains("so sanh"))
            return p.put("action","search").put("followUp",true).put("cheapest",true);
        if(!filters.isEmpty() && p.has("budget") && t.matches(".*(giam|doi|tang) ngan sach.*") && !p.has("category"))
            return p.put("action","search").put("followUp",true);
        if(eventPage!=null && t.startsWith("su kien bat dau luc may gio")) return p.put("action","detail").put("followUp",false);
        if(p.hasNonNull("activity") && Set.of("search","help","detail").contains(p.path("action").asText())){
            String activity=p.path("activity").asText();
            boolean sameActivity=activity.equals(filters.path("activity").asText());
            if(!sameActivity && filters.hasNonNull("activity") && (t.contains("so voi") || ChatIntent.compare(t))){
                p.remove(List.of("activity","category"));
                return p.put("action","compare").put("followUp",true).put("compareActivity",activity);
            }
            if(sameActivity && focus!=null && !p.has("city") && !p.has("from") && ChatIntent.priceQuestion(t))
                return p.put("action","detail").put("followUp",true);
            return p.put("action","search").put("followUp",(sameActivity || t.contains("cung duoc") || t.startsWith("doi sang")) && !ChatIntent.shift(t));
        }
        if(filters.hasNonNull("activity") && !p.has("city") && !p.has("category") && !p.has("from")
                && !p.has("choice") && !ChatIntent.compare(t) && !ChatIntent.shift(t)
                && !CHANGE.matcher(t).find()
                && (ChatIntent.priceQuestion(t) || p.has("quantity") &&
                    Set.of("search","help","detail").contains(p.path("action").asText()))){
            return p.put("action",focus==null?"search":"detail").put("followUp",true);
        }
        if(filters.path("askedHour").asBoolean() && t.matches("(co|ok|dong y|duoc|co nhe|u|uh|duoc nhe)[!. ]*"))
            return p.put("action","search").put("followUp",true).put("flexHour",true)
                    .put("fixedCity",true).put("fixedCategory",true);
        if(filters.path("askedBudget").asBoolean() && t.matches("co|ok|dong y|duoc"))
            return p.put("action","search").put("followUp",true).putNull("budget").put("cheapest",true);
        if(t.contains("qr") && !t.contains("check-in")) return p.put("action","qr");
        if(!ChatIntent.compare(t) && (p.has("startMinute") || ChatIntent.flexibleHour(t) || (p.has("from") && t.contains("chu nhat")))
                && (p.has("category") || !filters.isEmpty()) && !p.has("choice")){
            boolean keep=!filters.isEmpty() && !ChatIntent.shift(t) && (t.startsWith("doi sang ") || !p.has("city") ||
                    ChatCatalog.cityName(p.path("city").asText()).equals(ChatCatalog.cityName(filters.path("city").asText())));
            return p.put("action","search").put("followUp",keep);
        }
        if(!filters.isEmpty() && t.matches("(ca nhom|moi nguoi)[!.? ]*") && filters.has("budget"))
            return p.put("action",focus!=null?"detail":"search").put("followUp",true).put("perTicket",t.startsWith("moi"));
        if(focus!=null && p.has("quantity") && !p.has("choice") && !p.has("city") && !p.has("category") &&
                t.matches(".*(y minh la|tinh lai|di mot minh|di 1 minh).*"))
            return p.put("action","detail").put("followUp",true);
        if(t.contains("tru tien")||t.contains("mat tien")||t.contains("thanh toan lai")) return p.put("action","charged");
        if(ChatIntent.shift(t) && p.has("city") && p.has("category") && p.has("from")) return p;
        if(ChatIntent.shift(t)) return null;
        if(t.contains("dung goi y") && p.has("city") && p.has("category")) return p;
        if(t.contains("mua chung") && p.has("quantity") && (focus!=null||eventPage!=null))
            return p.put("action","detail").put("followUp",true);
        if(shown.size()>=2 && ChatIntent.compare(t) && !t.contains("cai nao re hon")){
            var refs=ChatIntent.refs(t);
            if(!refs.isEmpty()) p.put("choice",refs.getFirst());
            return p.put("action","compare").put("followUp",true);
        }
        if(!p.has("city") && !p.has("category") && (ChatIntent.fee(t)||ChatIntent.demo(t))){
            if(focus!=null || eventPage!=null || p.has("choice"))
                return p.put("action","detail").put("followUp",true);
            if(ChatIntent.fee(t)) return p.put("action","fees");
        }
        if(t.matches(".*(trang dang mo|trang web|su kien dang xem|su kien nay|o day).*") && eventPage!=null
                && t.matches(".*(dia chi|o dau|ngay nao|gia|bao nhieu|may gio).*")){
            p.remove("choice");
            return p.put("action","detail").put("followUp",false);
        }
        if(!ChatAnswers.policy(t).isEmpty() && (focus!=null || eventPage!=null || p.has("choice"))
                && !p.has("city") && !p.has("category") && !t.contains("tim ")){
            return p.put("action","detail").put("followUp",true);
        }
        if(filters.hasNonNull("city") && !filters.path("fixedCity").asBoolean()
                && filters.path("askedCity").asBoolean() && t.matches("(co|ok|dong y|duoc|co nhe|u|uh)[!. ]*"))
            return p.put("action","search").put("followUp",true).putNull("city");
        var change=CHANGE.matcher(t);
        if(change.find() && (!filters.isEmpty() || focus!=null || !shown.isEmpty() || eventPage!=null)){
            String number=change.group(2);
            int n=number==null?1:NUMBERS.contains(number)?NUMBERS.indexOf(number):Integer.parseInt(number);
            int sign=change.group(1).contains("them")?1:-1;
            int count=filters.path("quantity").asInt(1)+sign*n;
            p.put("quantity",count).put("followUp",true);
            return p.put("action",focus!=null||p.has("choice")||eventPage!=null?"detail":"search");
        }
        if(p.has("choice") && !shown.isEmpty() && !t.contains("so sanh"))
            return p.put("action","detail").put("followUp",true);
        var slot=Pattern.compile("\\b(?:suat|cai|buoi|chon) (?:ngay )?(\\d{1,2})[/-](\\d{1,2})(?:[/-](20\\d\\d))?\\b").matcher(t);
        if(!shown.isEmpty() && !p.has("category") && !p.has("city") && slot.find()){
            var matches=shown.stream().filter(ref->ref.day().getDayOfMonth()==Integer.parseInt(slot.group(1))
                    && ref.day().getMonthValue()==Integer.parseInt(slot.group(2))
                    && (slot.group(3)==null || ref.day().getYear()==Integer.parseInt(slot.group(3)))).toList();
            if(matches.size()==1){
                p.remove(List.of("from","to","fixedDate"));
                return p.put("action","detail").put("choice",shown.indexOf(matches.getFirst())+1).put("followUp",true);
            }
        }
        if(!shown.isEmpty() && !p.has("category") && !p.has("city") && !p.has("from")
                && !p.has("keyword") && !t.contains("tim ") && !t.contains("goi y")
                && Set.of("help","detail","search").contains(p.path("action").asText())){
            if(focus!=null && (p.has("quantity") || p.has("budget") || t.matches(
                    ".*\\b(o dau|dia diem|dia chi|may gio|khi nao|ngay nao|con ve|con bao nhieu ve|con cho|het ve|gia ve|bao nhieu tien|bao nhieu mot ve|du tien|du khong)\\b.*")))
                return p.put("action","detail").put("followUp",true);
            if(shown.size()>1 && p.has("quantity")) return p.put("action","search").put("followUp",true);
            if(shown.size()>1 && (t.matches(".*(cai nao re|suat nao re|lua chon nao re).*")))
                return p.put("action","compare").put("followUp",true);
        }
        if(!filters.isEmpty() && !p.has("category") && !p.has("keyword") &&
                (t.startsWith("con ") && p.has("city") || t.contains("ngay nao cung duoc")))
            return p.put("action","search").put("followUp",true);
        if(t.equals("xem o thanh pho khac") || t.equals("the loai nao cung duoc") ||
                t.equals("khong gioi han ngan sach") || t.equals("con tuan sau thi sao?") ||
                t.matches("chi o .*, ngay nao cung duoc"))
            return p.put("action","search").put("followUp",true);
        if(!shown.isEmpty() && focus==null && shown.size()>1 && !p.has("city") && !p.has("category") &&
                t.matches("(?:vay |the )?(?:dia chi|dia diem|may gio|o dau|con ve|gia ve|gia bao nhieu)(?: o dau| khong| the| vay| nhi)*[?! ]*"))
            return p.put("action","chooseEvent");
        if(focus!=null && !p.has("city") && t.matches(".*(vuot ngan sach|co du khong|het bao nhieu|gia bao nhieu|dia chi o dau).*"))
            return p.put("action","detail").put("followUp",true);
        if(Set.of("cach dat ve","xem ma qr","cam on","xin chao").contains(t)) return p;
        return null;
    }

    ObjectNode fallback(String message,boolean eventPage,LocalDate today){
        var p=ChatIntent.local(message,eventPage,today);
        String t=ChatController.fold(message);
        String action=p.path("action").asText();
        if(!Set.of("help","search","detail").contains(action)) return p;
        if(ChatIntent.shift(t)){
            if(!p.has("city") && !p.has("category") && !p.has("from")) return p.put("action","clarifySearch");
            return p.put("action","search").put("followUp",false);
        }
        if(p.has("city") || p.has("category")){
            return p.put("action","search").put("followUp",!filters.isEmpty() &&
                    !p.has("category") && !t.contains("tim "));
        }
        if(!filters.isEmpty() && t.matches(".*(tim |chuyen sang |thay doi dia diem|doi thanh pho|di o ).*") && !p.has("from"))
            return p.put("action","clarifySearch");
        var choice=Pattern.compile("\\b(?:cai|muc|su kien|lua chon|goi y|show|suat|phuong an|so) (?:thu |so )?(dau tien|dau|nhat|hai|ba|cuoi cung|cuoi|[1-9])\\b(?![/-]\\d| (?:nguoi|ve|dua|ban|khach|tuan))").matcher(t);
        if(choice.find() && !t.contains("so sanh")){
            int index=switch(choice.group(1)){
                case "hai"->2;case "ba"->3;
                case "dau","dau tien","nhat"->1;
                case "cuoi","cuoi cung"->shown.size();
                default->Integer.parseInt(choice.group(1));
            };
            if(index>0) return p.put("action","detail").put("choice",index);
        }
        if(t.matches("[1-9][?.! ]*") && !shown.isEmpty())
            return p.put("action","detail").put("choice",Character.digit(t.charAt(0),10));
        if(t.contains("so sanh")||t.contains("cai nao re") && !t.contains("re hon")) return p.put("action","compare");

        if(t.contains("re nhat") || t.contains("cai nao re hon")) p.put("cheapest",true);
        if(t.equals("ca nhom")||t.equals("moi nguoi")) return p.put("action","search").put("followUp",true);
        if(t.matches("(chao ban|xin chao|cam on|hello|hi)[!. ]*")) return p.put("action","social");
        if(!filters.isEmpty() && (p.size()>1||t.matches(".*(tuan sau|ngay nao|the loai|thanh pho khac|ngan sach|gia ve|bao nhieu).*"))){
            boolean specific=focus!=null && !p.has("from") && !t.matches(".*(tuan sau|tim |ngay khac|doi sang).*") && t.matches(".*(ve|bao nhieu|gia|nguoi).*");
            p.put("followUp",true).put("action",specific?"detail":"search");
        }
        return p;
    }
}
