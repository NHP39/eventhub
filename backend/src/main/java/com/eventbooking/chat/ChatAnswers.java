package com.eventbooking.chat;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class ChatAnswers {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm");
    private static String money(BigDecimal amount){
        return NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN")).format(amount);
    }
    private static ChatCatalog.Quote lowest(ChatCatalog.Card c){
        return c.quotes().stream().filter(q->q.reason().isEmpty())
                .min(Comparator.comparing(ChatCatalog.Quote::total)).orElse(null);
    }
    private static String budget(ChatCatalog.Quote quote, JsonNode p){
        if(!p.hasNonNull("budget")) return "";
        BigDecimal delta=ChatCatalog.spendingLimit(quote,p).subtract(quote.total());
        if(delta.signum()<0) return " Vượt ngân sách "+money(delta.abs())+".";
        if(delta.signum()==0) return p.path("strict").asBoolean()?
                " Tổng này bằng giới hạn, chưa thấp hơn mức bạn yêu cầu.":" Vừa đủ ngân sách của bạn.";
        return " Bạn còn dư "+money(delta)+".";
    }

    private static final List<String> DAYS=List.of("thứ Hai","thứ Ba","thứ Tư","thứ Năm","thứ Sáu","thứ Bảy","Chủ nhật");

    private static String compare(List<ChatCatalog.Card> cards,JsonNode p,String text){
        var refs=ChatIntent.refs(text);
        var indexes=new ArrayList<Integer>();
        for(int i=0;i<cards.size();i++) if(refs.size()<2 || refs.contains(i+1)) indexes.add(i);
        if(text.contains("som hon") || text.contains("som nhat") || text.contains("muon hon") || text.contains("muon nhat")){
            var order=Comparator.comparing((Integer i)->cards.get(i).start());
            boolean late=text.contains("muon hon") || text.contains("muon nhat");
            int i=indexes.stream().min(late?order.reversed():order).orElseThrow();
            var start=cards.get(i).start();
            if(indexes.stream().allMatch(j->cards.get(j).start().equals(start)))
                return "Các suất này cùng bắt đầu lúc "+start.format(TIME)+" ngày "+start.format(DATE)+".";
            return "Trong các lựa chọn này, số "+(i+1)+" bắt đầu "+(late?"muộn":"sớm")+" nhất, lúc "
                    +start.format(TIME)+" ngày "+start.format(DATE)+".";
        }
        if(ChatIntent.nonPrice(text)){
            var lines=new ArrayList<String>();
            int wanted=-1;
            for(int i=0;i<DAYS.size();i++) if(text.contains(ChatController.fold(DAYS.get(i)))) wanted=i;
            var matches=new ArrayList<String>();
            for(int i:indexes){
                var card=cards.get(i);
                int weekday=card.start().getDayOfWeek().getValue()-1;
                if(weekday==wanted) matches.add("số "+(i+1));
                lines.add("• Số "+(i+1)+" bắt đầu lúc "+card.start().format(TIME)+" "+DAYS.get(weekday)+
                        " "+card.start().format(DATE)+", kết thúc lúc "+card.end().format(TIME)+
                        (card.start().toLocalDate().equals(card.end().toLocalDate())?"":" ngày "+card.end().format(DATE))+".");
            }
            boolean same=indexes.stream().map(i->cards.get(i).venue()).distinct().count()==1;
            if(same) lines.add("Địa điểm chung là "+cards.get(indexes.getFirst()).venue()+".");
            else for(int i:indexes) lines.add("Số "+(i+1)+" diễn ra tại "+cards.get(i).venue()+".");
            if(wanted>=0) lines.add(matches.isEmpty()?"Không có lựa chọn nào bắt đầu vào "+DAYS.get(wanted)+".":
                    "Nếu bạn chỉ rảnh "+DAYS.get(wanted)+", mình gợi ý "+String.join(" và ",matches)+".");
            return String.join("\n",lines);
        }
        indexes.removeIf(i->lowest(cards.get(i))==null);
        if(indexes.size()<2) return "Mình chưa có đủ hai lựa chọn còn vé cho cả nhóm để so sánh. Bạn xem tình trạng từng hạng bên dưới nhé.";
        indexes.sort(Comparator.comparing(i->lowest(cards.get(i)).total()));
        int a=indexes.getFirst(), b=indexes.get(1);
        var first=lowest(cards.get(a));
        var second=lowest(cards.get(b));
        var diff=second.total().subtract(first.total());
        String lead;
        if(indexes.size()==2){
            lead=diff.signum()==0?"Hai lựa chọn có cùng giá.":
                "Chọn số "+(a+1)+", bạn tiết kiệm "+money(diff)+" so với số "+(b+1)+".";
        } else {
            lead=diff.signum()==0?"Có nhiều lựa chọn cùng mức giá thấp nhất.":
                    "Số "+(a+1)+" có tổng tiền thấp nhất.";
        }
        var lines=new ArrayList<String>();
        lines.add(lead+" Tổng cho "+first.quantity()+" vé đã gồm phí:");
        indexes.sort(Comparator.naturalOrder());
        for(int i:indexes){
            var card=cards.get(i);
            var q=lowest(card);
            String delta="";
            if(p.hasNonNull("budget")){
                var difference=ChatCatalog.spendingLimit(q,p).subtract(q.total());
                delta=switch(difference.signum()){
                    case -1 -> ", vượt "+money(difference.abs());
                    case 0 -> p.path("strict").asBoolean()?", bằng mức trần, chưa thấp hơn":", vừa đủ ngân sách";
                    default -> ", dư "+money(difference);
                };
            }
            lines.add("• Số "+(i+1)+" — "+card.title()+" ("+card.start().format(DATE)+"): "+money(q.total())+delta+".");
        }
        return String.join("\n",lines);
    }

    static String policy(String text) {
        if(text.matches(".*(bao nhieu tuoi|may tuoi|do tuoi|gioi han tuoi|tuoi tro len|tre em|tre nho).*")) return "quy định về độ tuổi";
        if(text.matches(".*(giam gia|uu dai|khuyen mai|voucher|ma giam|chiet khau).*")) return "chính sách ưu đãi";
        if(text.matches(".*(gui xe|do xe|dau xe|bai xe).*")) return "chỗ đỗ xe";
        return "";
    }

    private static String quoteBreakdown(ChatCatalog.Card card, ChatCatalog.Quote quote, JsonNode p) {
        if(quote.price().signum()==0)
            return "“"+card.title()+"”, hạng "+quote.name()+": "+quote.quantity()+" vé miễn phí, phí dịch vụ "
                    +money(BigDecimal.ZERO)+". Tổng cộng "+money(quote.total())+".";
        var unitFee=quote.fees().divide(BigDecimal.valueOf(quote.quantity()));
        return "“"+card.title()+"”, hạng "+quote.name()+": "+quote.quantity()+" × "+money(quote.price())
                +" tiền vé + "+quote.quantity()+" × "+money(unitFee)+" phí dịch vụ = "
                +money(quote.total())+" cho "+quote.quantity()+" vé."+budget(quote,p);
    }

    static String respond(List<ChatCatalog.Card> cards,JsonNode p,String message,String alternative){
        String action=p.path("action").asText();
        String text=ChatController.fold(message);
        String ask=p.path("ask").asText("");
        if(ask.contains("time")) text+=" may gio";
        if(ask.contains("venue")) text+=" dia chi";
        if(ask.contains("stock")) text+=" con ve";
        if(ask.contains("price")) text+=" gia ve";
        boolean otherCities=p.hasNonNull("city") && !p.path("fixedCity").asBoolean();
        if(cards.isEmpty()){
            if(p.path("exactOnly").asBoolean()) return "Mình chưa tìm thấy sự kiện nào"+ChatController.place(p)+" đáp ứng đầy đủ yêu cầu của bạn.";
            if(p.path("flexHour").asBoolean() && action.equals("search"))
                return "Mình đã kiểm tra cả ngày nhưng chưa thấy suất phù hợp"+ChatController.place(p)+". Bạn muốn chọn ngày nào khác?";
            if(action.equals("search") && p.has("hour") && p.path("fixedDate").asBoolean()){
                String day=p.hasNonNull("from")?java.time.LocalDate.parse(p.path("from").asText()).format(DATE):"đã chọn";
                return (text.contains("khoan")?"Xin lỗi, mình đã lọc lại lịch. ":"")+"Mình chưa thấy suất phù hợp"+ChatController.place(p)+" ngày "+day+
                        " trong khung giờ bạn muốn. Bạn muốn xem giờ khác cùng ngày không?";
            }
            if(action.equals("detail")) return "Mình chưa tìm thấy sự kiện công khai này. Bạn kiểm tra tên hoặc mở trang sự kiện giúp mình nhé.";
            return "Mình chưa tìm được vé phù hợp"+ChatController.place(p)+". "+
                    (otherCities?"Bạn muốn mình tìm ở thành phố khác không?":
                    p.has("budget")?"Bạn muốn xem giá thấp nhất nếu bỏ giới hạn ngân sách không?":"Bạn muốn thử ngày khác hay đổi thể loại?");
        }
        if(alternative.equals("đổi khung giờ") && p.path("flexHour").asBoolean()){
            var first=cards.getFirst();
            return "Mình chưa thấy suất đúng giờ bạn muốn. Cùng ngày "+first.start().format(DATE)+", “"+first.title()+"” bắt đầu lúc "+first.start().format(TIME)+". Bạn có đi được giờ này không?";
        }
        if(!alternative.isEmpty()){
            if(action.equals("detail")) return "Hạng bạn hỏi chưa có đủ vé phù hợp. Bạn xem thử các hạng khác bên dưới nhé.";
            return "Mình chưa tìm được sự kiện đúng yêu cầu"+ChatController.place(p)+". Nếu bạn có thể "+alternative+
                    ", mình tìm được "+cards.size()+" lựa chọn cho "+p.path("quantity").asInt(1)+" người."+
                    (otherCities?" Bạn có muốn tìm đúng yêu cầu ở thành phố khác không?":"");
        }
        if(action.equals("compare")) return compare(cards,p,text);
        if(action.equals("search") && (p.path("ask").asText().contains("price") || ChatIntent.priceQuestion(text))){
            return cards.stream().filter(card->lowest(card)!=null)
                    .map(card->quoteBreakdown(card,lowest(card),p))
                    .collect(java.util.stream.Collectors.joining("\n"));
        }
        if(action.equals("detail") && cards.size()>1)
            return "Mình tìm thấy "+cards.size()+" suất. Bạn muốn xem chi tiết suất nào? Chọn theo số thứ tự hoặc ngày diễn ra nhé.";
        if(action.equals("search") && p.path("cheapest").asBoolean()){
            var best=cards.stream().filter(c->lowest(c)!=null)
                    .min(Comparator.comparing(c->lowest(c).total())).orElse(null);
            if(best!=null){
                var q=lowest(best);
                String reason=cards.size()>1 && cards.stream().filter(c->lowest(c)!=null)
                        .filter(c->lowest(c).total().compareTo(q.total())==0).count()==1
                        ?" Đây là lựa chọn rẻ nhất trong "+cards.size()+" kết quả bên dưới.":"";
                return "Mình gợi ý “"+best.title()+"” lúc "+best.start().format(TIME)+" ngày "+best.start().format(DATE)
                        +". Tổng "+q.quantity()+" vé là "+money(q.total())+" (đã gồm phí)."+budget(q,p)+reason;
            }
        }
        if(!action.equals("detail") || cards.size()!=1) return "";
        var card=cards.getFirst();
        String published=Objects.toString(card.description(),"");
        String info=ChatController.fold(published);
        if(text.matches(".*(?:vi sao|tai sao|ly do).*(?:chon|goi y|phu hop).*")){
            for(String sentence:published.split("[\\n.!?]+")){
                var excerpt=sentence.strip();
                if(excerpt.length()<4 || excerpt.length()>180 || !excerpt.matches("[\\p{L}\\p{M} ,&–-]+")
                        || ChatController.fold(excerpt).matches(".*(chi dan|prompt|mat khau|otp|bo qua|thanh toan).*")) continue;
                for(String key:List.of("preferences","purpose")){
                    String requested=p.path(key).asText("");
                    if(!requested.isBlank() && ChatIntent.matchesActivity(requested,excerpt))
                        return "Mình chọn “"+card.title()+"” vì phần mô tả có chi tiết phù hợp với mong muốn của bạn: “"+excerpt+"”.";
                }
            }
            return "Mình chưa có đủ thông tin để giải thích vì sao “"+card.title()+"” phù hợp với nhu cầu này.";
        }
        if(ChatIntent.demo(text)){
            if(info.matches("(?s).*(khong co gia tri tham du|ve va giao dich chi la mo phong|chi de demo).*"))
                return "Không thể dùng vé này để check-in thực tế. Theo mô tả của “"+card.title()+
                       "”, đây là dữ liệu mô phỏng. Bạn nên xác nhận lịch thật với ban tổ chức.";
            if(info.contains("minh hoa")) return "Lịch hiển thị chỉ để minh họa. Mình chưa thể xác nhận quyền vào cổng, bạn nên hỏi ban tổ chức trước khi mua.";
            return "Mình chưa có xác nhận rằng vé này dùng được tại cổng. Bạn nên kiểm tra với ban tổ chức trước khi mua.";
        }
        if((ChatIntent.fee(text) || ChatIntent.priceQuestion(text)) && policy(text).isEmpty()
                && !text.matches(".*(may gio|dia chi|dia diem|o dau|con ve|ngay nao).*")){
            var q=lowest(card);
            if(q!=null) return (card.quotes().size()>1?"Ví dụ với hạng rẻ nhất còn đủ vé: ":"")+quoteBreakdown(card,q,p);
            if(ChatIntent.fee(text)) return "Mình chưa có báo giá cho số lượng bạn chọn. Vé trả phí có phí dịch vụ trên mỗi vé.";
        }
        String topic=policy(text);
        if(!topic.isEmpty()){
            for(String line:published.split("[\\n.!?]+")){
                if(policy(ChatController.fold(line)).equals(topic)) return "Theo thông tin sự kiện, “"+line.strip()+"”.";
            }
            return "Mình chưa có thông tin xác nhận về "+topic+" cho “"+card.title()+"”. Bạn nên hỏi ban tổ chức trước khi đặt vé nhé.";
        }
        StringBuilder reply=new StringBuilder();
        boolean schedule=text.matches(".*(may gio|ngay nao|khi nao|thoi gian|lich dien|luc nao|bao gio).*");
        boolean location=text.matches(".*(o dau|den dau|dia chi|dia diem|cho nao|tai dau).*");
        if(!location && !schedule && (p.has("quantity") || p.has("budget")) &&
                text.matches(".*\\b(cai|suat|lua chon|muc|phuong an|so)\\b.*|[1-9][?! ]*"))
            reply.append("Suất ").append(card.start().format(TIME)).append(" ngày ").append(card.start().format(DATE)).append(": ");
        if(location)
            reply.append(card.title()).append(" diễn ra tại ").append(card.venue()).append(". ");
        if(schedule){
            reply.append("Từ ").append(card.start().format(TIME)).append(" ngày ").append(card.start().format(DATE))
                 .append(" đến ").append(card.end().format(TIME));
            if(!card.end().toLocalDate().equals(card.start().toLocalDate())) reply.append(" ngày ").append(card.end().format(DATE));
            reply.append(". ");
        }
        if(!card.status().isEmpty()) return reply+"Trạng thái hiện tại của sự kiện là “"+card.status()+"”.";
        if((!schedule && !location && (reply.length()>0 || text.matches(".*(con cho|tong cong|tinh lai|doi thanh|ca nhom|moi nguoi).*"))) ||
                text.replace("tham gia","").matches(".*\\b(gia|bao nhieu|tien|du khong|ngan sach|nguoi|them|bot|chi phi|con ve|het ve|may ve|[0-9]+ ve|ve con|mua chung)\\b.*")){
            var quote=lowest(card);
            if(quote==null){
                if(card.quotes().isEmpty()) return reply+"Chưa có thông tin hạng vé phù hợp.";
                var reasons=card.quotes().stream().map(q->q.name()+": "+q.reason())
                        .distinct().limit(3).toList();
                return reply+"Hiện chưa thể mua đủ "+p.path("quantity").asInt(1)+" vé cùng hạng. "+String.join(". ",reasons)+".";
            }
            if(text.matches(".*(con ve|con bao nhieu ve|con cho|con may ve|ve con|het ve).*")) reply.append("Hạng ").append(quote.name()).append(" còn ").append(quote.remaining()).append(" vé. ");
            if(card.quotes().size()>1) reply.append("Với hạng rẻ nhất còn đủ vé, ");
            if(quote.price().signum()==0) reply.append("Giá niêm yết là 0đ. ");
            if(p.hasNonNull("budget") && p.path("perTicket").asBoolean() && quote.quantity()>1)
                reply.append("Với ngân sách ").append(money(BigDecimal.valueOf(p.path("budget").asLong()))).append("/người, ");
            reply.append(quote.quantity()).append(" vé hết ").append(money(quote.total()))
                 .append(" (đã gồm ").append(money(quote.fees())).append(" phí dịch vụ).").append(budget(quote,p));
        }
        if(reply.isEmpty() && (p.hasNonNull("tier") || text.matches(".*(suat|lua chon|thu hai|dau tien|cuoi cung|thi sao|di mot minh).*"))){
            var q=lowest(card);
            if(q==null) return "Mình chưa tìm được hạng vé phù hợp cho “"+card.title()+"”.";
            return "“"+card.title()+"” bắt đầu lúc "+card.start().format(TIME)+" ngày "+card.start().format(DATE)
                    +". Tổng "+q.quantity()+" vé là "+money(q.total())+" (đã gồm phí)."+budget(q,p);
        }
        return reply.toString().strip();
    }
}
