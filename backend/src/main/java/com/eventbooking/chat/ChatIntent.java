package com.eventbooking.chat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/** Interpret explicit constraints and references independently of model availability. */
final class ChatIntent {
    // Parse before fold() strips the separators in Vietnamese amounts.
    private static final Pattern MONEY=Pattern.compile(
            "(?<![\\d.,])([0-9]{1,3}(?:[., ]\\d{3})+|\\d{1,9}(?:[.,]\\d{1,2})?)\\s*(k|tr|trieu|nghin|ngan|vnd|dong|d|₫)(?!\\p{L})");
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
    private static final Pattern CANDLE=Pattern.compile("\\b(lam nen|nen thom|candle making)\\b");
    private static final Pattern POTTERY=Pattern.compile("\\b(lam gom|nan gom|xoay gom|pottery)\\b");

    static String activity(String text) {
        if (CANDLE.matcher(text).find()) return "candle";
        if (POTTERY.matcher(text).find()) return "pottery";
        return "";
    }

    static boolean matchesActivity(String activity, String title) {
        return switch (activity) {
            case "candle" -> CANDLE.matcher(title).find();
            case "pottery" -> POTTERY.matcher(title).find();
            default -> true;
        };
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
        if(!fullDate && p.hasNonNull("activity")) match=SHORT_DATE.matcher(t);
        if(fullDate || p.hasNonNull("activity") && match.find()){
            try{
                int day=Integer.parseInt(match.group(1));
                int month=Integer.parseInt(match.group(2));
                var date=fullDate?LocalDate.of(Integer.parseInt(match.group(3)),month,day):MonthDay.of(month,day).atYear(today.getYear());
                if(!fullDate && date.isBefore(today)) date=LocalDate.of(today.getYear()+1,month,day);
                p.put("from",date.toString()).put("to",date.toString()).put("fixedDate",true);
            } catch(DateTimeException invalid){p.put("action","invalidDate");}
        }
        if(fee(t) && p.path("budget").asLong()==0) p.remove(List.of("budget","strict","perTicket"));
    }

    private static final Pattern AFTER=Pattern.compile("\\b(sau|tu)\\s*([01]?\\d|2[0-3])\\s*(?:h|gio|:)([0-5]\\d)?\\b");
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
