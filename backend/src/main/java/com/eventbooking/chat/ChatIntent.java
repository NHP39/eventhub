package com.eventbooking.chat;

import com.fasterxml.jackson.databind.node.*;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/** Interpret explicit constraints and references independently of model availability. */
final class ChatIntent {
    static ObjectNode local(String s,boolean page,LocalDate today) {
        String t=ChatController.fold(s);
        var p=JsonNodeFactory.instance.objectNode();
        String action=t.contains("huy")||t.contains("hoan tien")?"cancel":
                t.contains("mat khau")?"password":t.contains("dang ky")?"register":
                t.contains("yeu thich")?"favorite":t.matches(".*(qr|in ve|pdf|tai ve|ve cua toi).*")?"qr":
                t.contains("thanh toan")||t.contains("zalopay")?"pay":
                t.matches(".*(cach dat|huong dan|dat ve|mua ve nhu).*")?"book":
                page?"detail":t.matches(".*(su kien|show|nhac|cuoi tuan|concert|workshop|tim |goi y|the thao|ngay mai).*")?"search":"help";
        p.put("action",action);
        if(t.contains("ha noi") || t.matches(".*\\bhn\\b.*")) p.put("city","ha noi");
        if(t.matches(".*(hcm|sai gon|ho chi minh|\\bsg\\b).*")) p.put("city","ho chi minh");
        if(t.contains("da nang")) p.put("city","da nang");
        if(t.matches(".*\\b(nhac|concert)\\b.*")) p.put("category","CONCERT");
        if(t.contains("workshop")) p.put("category","WORKSHOP");
        if(t.contains("the thao")) p.put("category","SPORTS");
        if(t.contains("vip")) p.put("tier","VIP");
        var qty=Pattern.compile("(\\d{1,4})\\s*(ve|nguoi|dua|khach|ban)\\b").matcher(t);
        if(qty.find()) p.put("quantity",Integer.parseInt(qty.group(1)));
        else {
            var words=Pattern.compile("\\b(mot|hai|ba|bon|nam|sau|bay|tam|chin|muoi) (nguoi|ve|dua|khach|ban)\\b").matcher(t);
            if(words.find()) p.put("quantity",1+List.of("mot","hai","ba","bon","nam","sau","bay","tam","chin","muoi").indexOf(words.group(1)));
        }
        if(t.matches(".*(di mot minh|di 1 minh|chi minh minh).*")) p.put("quantity",1);
        else if(!p.has("quantity") && t.matches(".*(minh (voi|va|cung) (nguoi yeu|ban gai|ban trai)|hai vo chong|ca hai dua).*")) p.put("quantity",2);
        if(t.matches(".*(hai|2) vo chong (va |voi |cung )?(mot|1) (be|con).*")) p.put("quantity",3);
        String activity=ChatIntent.activity(t);
        if(!activity.isEmpty() && (!p.has("city") || !ChatCatalog.cityName(activity).equals(ChatCatalog.cityName(p.path("city").asText()))))
            p.put("activity",activity);
        if(t.contains("re nhat")) p.put("cheapest",true);
        if(t.contains("som nhat")) p.put("sort","earliest");
        if((t.contains("thich ") && t.contains("tu van") && !p.has("activity"))
                || t.startsWith("goi y ") && activity.contains(" de "))
            p.put("action","clarifySearch");
        ChatIntent.parseBudget(p,s);
        if(t.contains("cuoi tuan")){
            LocalDate sun=today.plusDays(7-today.getDayOfWeek().getValue());
            p.put("from",sun.minusDays(1).toString()).put("to",sun.toString());
        } else if(t.contains("ngay mai")||t.contains("hom nay")){
            var day=today.plusDays(t.contains("ngay mai")?1:0).toString();
            p.put("from",day).put("to",day);
        }
        ChatIntent.parseLocal(p,t,today);
        ChatIntent.schedule(p,t,today);
        return p;
    }

    // Parse before fold() strips the separators in Vietnamese amounts.
    private static final Pattern MONEY=Pattern.compile(
            "(?<![\\d.,])([0-9]{1,3}(?:[., ]\\d{3})+|\\d{1,9}(?:[.,]\\d{1,2})?)\\s*(k|tr|trieu|nghin|ngan|vnd|dong|d|₫)(?!\\p{L})");
    static boolean multipleAmounts(String message){
        var amounts=MONEY.matcher(ChatController.fold(message.replace(".",",")));
        return amounts.find() && amounts.find();
    }
    static void parseBudget(ObjectNode p,String message){
        String t=ChatController.fold(message.replace(".",","));
        var match=MONEY.matcher(t);
        if(!match.find()) return;
        String value=match.group(1).replace(" ","");
        if(value.matches("\\d{1,3}(,\\d{3})+")) value=value.replace(",","");
        long unit=switch(match.group(2)){
            case "trieu","tr" -> 1000000L;
            case "k","nghin","ngan" -> 1000L;
            default -> 1L;
        };
        var amount=new java.math.BigDecimal(value.replace(',','.')).multiply(java.math.BigDecimal.valueOf(unit));
        if(amount.stripTrailingZeros().scale()>0 || amount.precision()-amount.scale()>15) return;
        p.put("budget",amount.longValue()).put("strict",t.contains("duoi") || t.contains("nho hon"))
         .put("perTicket",t.matches(".*(?:/\\s*|moi |tren mot )(?:nguoi|ve|dua)\\b.*"));
    }

    private static final Pattern DATE=Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})[/-](20\\d\\d)\\b");
    private static final Pattern SHORT_DATE=Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})\\b(?![/-]\\d)");
    // Only complete, unambiguous utterances bypass the planner.
    static boolean fast(String t,Conversation memory,Long page){
        String q=t.replaceFirst("[?! .]+$","");
        if(Set.of("xem ma qr cua ve o dau","cach dat ve","xem ma qr","cam on","xin chao","ca nhom","moi nguoi",
                "xem o thanh pho khac","the loai nao cung duoc","khong gioi han ngan sach",
                "xem gio khac cung ngay","so sanh cac lua chon").contains(q)) return true;
        if(page!=null && Set.of("gia ve su kien nay bao nhieu","su kien nay to chuc o dau","su kien bat dau luc may gio").contains(q)) return true;
        if(page==null && memory.shown().isEmpty() && memory.filters().isEmpty()) return false;
        return q.matches("(?:may gio|o dau|dia chi|gia ve|gia bao nhieu|con ve khong|[1-3]|(?:suat|so|muc) (?:so )?[1-3]|(?:them |bot |doi thanh |tinh lai )?(?:[0-9]{1,4}|mot|hai|ba) (?:ban|nguoi|ve)(?: nua)?(?: thi sao)?)");
    }

    static String activity(String text) {
        var m=Pattern.compile("\\b(?:workshop|trai nghiem|lop|muon|so voi|doi sang) +(.+?)?(?= (?:o|tai|cho|ngay|nao|thi|cuoi|tuan|luc|sau|tu|duoi|voi|tong|vao|cung|hom|chu nhat|ha noi|tp|hcm|hue|\\d+)\\b|[,?!]|$)").matcher(text);
        if(!m.find() || m.group(1)==null) return "";
        String phrase=m.group(1).strip();
        if(phrase.matches("(?:o|tai|cho|ngay|nao|cuoi|tuan|luc|sau|tu|duoi|voi|tong|vao|hom|chu nhat|ha noi|tp|hcm|hue|\\d+|di|tim|xem|concert|workshop)\\b.*")) return "";
        // In offline mode, use the verb and its direct object for informal "muốn làm ..." phrases.
        if(m.group().startsWith("muon lam ") && phrase.split(" ").length==3)
            return phrase.substring(0,phrase.lastIndexOf(' '));
        return phrase.length()<=70?phrase:"";
    }

    static boolean matchesActivity(String activity,String title){
        if(activity.isBlank()) return true;
        var words=Set.copyOf(Arrays.asList(ChatController.fold(title).split("[^a-z0-9]+")));
        var terms=ChatController.fold(activity).split("\\s+");
        return Arrays.stream(terms).allMatch(words::contains);
    }

    static boolean priceQuestion(String text) {
        return text.matches(".*(tong tien|tong (cong|chi phi)|het bao nhieu|bao nhieu (tien|cho|ca phi)|bao nhieu.*(?:mot|1) ve|gia (ve|bao nhieu)|ca phi|gom phi|phi dich vu).*");
    }
    private static final Pattern REF=Pattern.compile(
            "\\b(?:(?:cai|muc|su kien|lua chon|goi y|show|suat|so) (?:thu |so )?|thu |(?:va|voi|hon|so voi) (?:so )?)(dau tien|dau|nhat|hai|ba|[1-9])\\b(?! (?:nguoi|ve|ban|dua|khach))");
    static List<Integer> refs(String t){
        var out=new LinkedHashSet<Integer>();
        var matcher=REF.matcher(t.replace("thu hai tuan","ngay tuan"));
        while(matcher.find()){
            out.add(switch(matcher.group(1)){
                case "dau","dau tien","nhat"->1;
                case "hai"->2;
                case "ba"->3;
                default->Integer.parseInt(matcher.group(1));
            });
        }
        return List.copyOf(out);
    }
    static boolean fee(String t){
        return t.matches(".*(ve 0 ?(d|dong|vnd)|ve mien phi|phi dich vu|tai sao.*phi|sao.*tra tien|sao.*mat phi|sao.*thu phi).*");
    }
    static boolean demo(String t){
        return t.matches(".*(that khong|that hay|co that|demo|mo phong|minh hoa|check[ -]?in|vao cong|su dung duoc khong|gia tri tham du).*");
    }
    static boolean shift(String t){
        return t.matches(".*(doi y|tim cai khac|tim su kien khac|bo qua.*truoc|gio chi muon|tim moi).*");
    }
    static boolean compare(String t){
        return t.matches(".*(so sanh|khac nhau|khac gi|ngoai gia|re hon|dat hon|mac hon|chenh|cai nao re|tiet kiem duoc|som hon|som nhat|muon hon|muon nhat).*");
    }
    static boolean nonPrice(String t){
        return t.matches(".*(ngoai gia|khong (so sanh|xet|tinh) gia|khac nhau|khac gi|chi ranh|khac ngay|khac gio|lich dien).*");
    }

    static void parseLocal(ObjectNode p,String t,LocalDate today){
        if(t.matches(".*\\bhue\\b.*")) p.put("city","Huế");
        if(t.contains("le hoi")) p.put("category","FESTIVAL");
        if(t.contains("hoi nghi")||t.contains("trien lam")) p.put("category","CONFERENCE");
        if(t.contains("kich noi")) p.put("category","THEATER");
        var match=DATE.matcher(t);
        boolean fullDate=match.find();
        if(!fullDate) match=SHORT_DATE.matcher(t);
        if(fullDate || match.find()){
            try{
                int day=Integer.parseInt(match.group(1));
                int month=Integer.parseInt(match.group(2));
                var date=fullDate?LocalDate.of(Integer.parseInt(match.group(3)),month,day):LocalDate.of(today.getYear(),month,day);
                if(!fullDate && date.isBefore(today)) date=LocalDate.of(today.getYear()+1,month,day);
                p.put("from",date.toString()).put("to",date.toString()).put("fixedDate",true);
            } catch(DateTimeException invalid){p.put("action","invalidDate");}
        }
        if(fee(t) && p.path("budget").asLong()==0) p.remove(List.of("budget","strict","perTicket"));
    }

    private static final Pattern AFTER=Pattern.compile("\\b(sau|tu)\\s*([01]?\\d|2[0-3])\\s*(?:h|gio|:)([0-5]\\d)?\\b");
    // Only repair the inclusive minute boundary for one explicit "sau HH:mm".
    static void exclusiveHour(ObjectNode p,String text){
        var match=AFTER.matcher(text);
        if(!match.find() || !match.group(1).equals("sau")) return;
        int minute=60*Integer.parseInt(match.group(2))+(match.group(3)==null?0:Integer.parseInt(match.group(3)));
        if(!match.find() && p.path("startMinute").asInt(minute)==minute) p.put("startMinute",minute+1);
    }

    static boolean flexibleHour(String t){
        return t.matches(".*(gio khac|doi gio|khung gio khac|gio nao cung duoc).*");
    }
    static void schedule(ObjectNode p,String t,LocalDate today){
        if(t.matches(".*\\b(chu nhat|cn)\\b.*") && !DATE.matcher(t).find()
                && !(p.hasNonNull("activity") && SHORT_DATE.matcher(t).find())){
            var sun=today.plusDays(7-today.getDayOfWeek().getValue()+(t.contains("tuan sau")?7:0));
            p.put("from",sun.toString()).put("to",sun.toString()).put("fixedDate",true);
        }
        var time=AFTER.matcher(t);
        if(time.find()){
            int h=Integer.parseInt(time.group(2)), min=time.group(3)==null?0:Integer.parseInt(time.group(3));
            p.put("hour",h).put("startMinute",60*h+min+(time.group(1).equals("sau")?1:0));
        }
        if(flexibleHour(t)){
            if(!p.has("startMinute")) p.remove("hour");
            p.put("flexHour",true).put("fixedCity",true).put("fixedDate",true).put("fixedCategory",true);
        }
    }

    static void constraints(ObjectNode p,String t){
        if(t.matches(".*(neu khong co thi bao|dung goi y|khong (can |muon )?(goi y|de xuat)|chi dung yeu cau|khong co thi thoi).*"))
            p.put("exactOnly",true);
        if(t.matches(".*(chi muon di|chi tim|chi xem|dung the loai|khong doi the loai).*") && p.has("category"))
            p.put("fixedCategory",true);
        if(t.matches(".*(chi ranh|chi di duoc|khong doi ngay|dung ngay|tuan nay thoi|ngay khac khong).*")||DATE.matcher(t).find())
            p.put("fixedDate",true);
        if(t.contains("ngay nao cung duoc")) p.remove(List.of("fixedDate","exactOnly"));
        if(t.contains("the loai nao cung duoc")) p.remove(List.of("fixedCategory","exactOnly"));
        if(t.contains("goi y them")||t.contains("chap nhan phuong an khac")) p.remove("exactOnly");
    }
}
