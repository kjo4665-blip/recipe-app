package com.levelup.receipts.app;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 카드 결제 문자·알림 글에서 금액·날짜·가게·카드 끝4자리를 뽑는다. 이름·누적금액은 버린다. */
public final class PayParser {
    public static final class Info {
        public String kind = "approve"; // approve | cancel | deposit | withdraw
        public String company = "";     // 신한, KB ...
        public String card = "";        // 끝 4자리
        public long amount;
        public String date = "";        // yyyy-MM-dd
        public String time = "";        // HH:mm
        public String place = "";
        public String install = "";     // "3개월" 또는 ""
        public boolean noDate;          // 글에 날짜가 없어 받은 시각을 씀
        public String key() { return kind + "|" + card + "|" + amount + "|" + date + "|" + time; }
        @Override public String toString() { return kind + " " + company + " " + card + " " + amount + " " + date + " " + time + " [" + place + "] " + install; }
    }

    private static final Pattern SHINHAN = Pattern.compile(
        "신한카드\\((\\d{4})\\)(승인|취소)\\s+\\S+\\s+([\\d,]+)원\\(\\s*([^)]*?)\\s*\\)\\s*(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})\\s*(.*?)\\s*(?:누적\\s*-?[\\d,]+원)?\\s*$");
    // 신한 SOL페이 푸시: [신한카드(5620)승인] 김*진 - 승인금액: 147,640원( 3개월) - ...
    private static final Pattern SH_HEAD = Pattern.compile("신한카드\\s*\\((\\d{4})\\)\\s*(승인\\s*취소|승인|취소)");
    private static final Pattern SH_AMT = Pattern.compile("(?:승인|취소)\\s*금액\\s*[:：]?\\s*-?\\s*([\\d,]+)\\s*원(?:\\s*\\(\\s*(일시불|\\d+\\s*개월)\\s*\\))?");
    private static final Pattern SH_DT = Pattern.compile("(\\d{1,2})\\s*[/.월-]\\s*(\\d{1,2})\\s*일?\\)?\\s+(\\d{1,2}):(\\d{2})");
    private static final Pattern SH_PLACE = Pattern.compile("(?:가맹점\\s*명?|이용\\s*가맹점|사용처|이용처)\\s*[:：]\\s*(.+?)(?=\\s+-\\s|\\s*누적|\\s*$)");
    // IBK 문자: IBK기업BC(8236)승인 김*오님 647,930원 일시불 01/02 00:15 가맹점
    private static final Pattern IBK_SMS = Pattern.compile(
        "IBK\\s*(?:기업)?\\s*(?:BC)?\\s*\\((\\d{4})\\)\\s*(승인\\s*취소|승인|취소)\\s+\\S+\\s+([\\d,]+)원\\s*(일시불|\\d+\\s*개월)?\\s+(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})\\s*(.*?)\\s*(?:누적.*)?$");
    // IBK 카드 앱: 카드 승인내역 알림 가맹점 647,930원 일시불 승인 카드(8236) | 2027.01.02 00:15:40
    private static final Pattern IBK_APP = Pattern.compile(
        "(.*?)\\s*([\\d,]+)원\\s*(일시불|\\d+\\s*개월)?\\s*(승인\\s*취소|승인|취소)\\s*카드\\s*\\((\\d{4})\\)\\s*\\|\\s*(\\d{4})\\.(\\d{1,2})\\.(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})");
    private static final Pattern KBPAY = Pattern.compile(
        "\\[KB Pay[^\\]]*\\]\\s*(?:신용|체크)?\\s*(\\d{4})\\s+(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})\\s+([\\d,]+)원\\s+(.*?)\\s+(승인|취소)");
    // 우리카드(WON): [일시불.승인(6485)]11/27 17:14 33,320원 / 누적:18,970,990원 가맹점
    private static final Pattern WOORI = Pattern.compile(
        "\\[\\s*(일시불|\\d+개월)?[.\\s]*(승인|취소)\\((\\d{4})\\)\\s*\\]\\s*(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})\\s+([\\d,]+)원\\s*(?:/\\s*누적\\s*:?\\s*-?[\\d,]+원)?\\s*(.*)$");
    // 결제 알림 앱: 33,320원 결제 우리카드 | JB㈜(일시불)  (날짜가 없어 받은 시각을 쓴다)
    private static final Pattern WALLET = Pattern.compile(
        "([\\d,]+)원\\s*(결제\\s*취소|결제|취소)\\s+(\\S*?)카드\\s*\\|\\s*(.+?)\\s*(?:\\((일시불|\\d+개월)\\))?\\s*$");
    // 은행 입출금 알림
    // KB: 김*환(레벨업PC 님 12/14 23:22 387201-**-***460 오거닉스타워 스마트폰출금 3,114,690 잔액88,949
    private static final Pattern BANK_KB = Pattern.compile(
        "(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})\\s+([\\d*]{2,}(?:-[\\d*]+)+)\\s+(.*?)\\s*(\\S*(?:입금|출금))\\s+([\\d,]+)\\s*원?\\s*잔액");
    // 농협: 농협 입금4,000원 11/29 16:32 302-****-8908-71 최아영 잔액...
    private static final Pattern BANK_NH = Pattern.compile(
        "(입금|출금)\\s*([\\d,]+)원\\s*(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})\\s+([\\d*]{2,}(?:-[\\d*]+)+)\\s+(.*?)\\s*잔액");
    private static final String[] BANKS = {"KB국민","국민","농협","NH","신한","우리","하나","기업","IBK","카카오뱅크","토스뱅크","케이뱅크","SC제일","씨티","새마을","신협","우체국","수협","부산","대구","경남","광주","전북"};
    // 삼성 월렛(삼성페이): ₩367,160 결제 완료 코스트코코리아
    private static final Pattern SWALLET = Pattern.compile(
        "₩\\s*([\\d,]+)\\s*(결제\\s*완료|결제\\s*취소|결제|취소|환불)\\s*(.*)$");
    private static final Pattern GENERIC_AMT = Pattern.compile("([\\d]{1,3}(?:,\\d{3})+|\\d{3,})원");
    private static final Pattern GENERIC_DT = Pattern.compile("(\\d{1,2})/(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})");
    private static final Pattern GENERIC_CARD = Pattern.compile("(?:\\((\\d{4})\\)|(?:신용|체크)\\s*(\\d{4}))");
    private static final String[] COMPANIES = {"신한","KB","국민","삼성","현대","롯데","하나","우리","NH","농협","BC","비씨","IBK","기업","씨티","카카오","토스"};

    private PayParser() {}

    public static Info parse(String raw) { return parse(raw, Calendar.getInstance(), ""); }
    public static Info parse(String raw, Calendar now) { return parse(raw, now, ""); }

    public static Info parse(String raw, Calendar now, String pkg) {
        if (raw == null) return null;
        String t = raw.replace("[Web발신]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty() || t.contains("거절")) return null;
        Matcher m = SHINHAN.matcher(t);
        if (m.find()) {
            Info i = new Info();
            i.company = "신한"; i.card = m.group(1);
            i.kind = "취소".equals(m.group(2)) ? "cancel" : "approve";
            i.amount = num(m.group(3));
            String ins = m.group(4).replaceAll("\\s+", "");
            i.install = ins.equals("일시불") ? "" : ins;
            i.date = date(now, m.group(5), m.group(6)); i.time = time(m.group(7), m.group(8));
            i.place = m.group(9).trim();
            return ok(i);
        }
        Matcher head = SH_HEAD.matcher(t), amt = SH_AMT.matcher(t);
        if (head.find() && amt.find()) {
            Info i = new Info();
            i.company = "신한"; i.card = head.group(1);
            i.kind = head.group(2).contains("취소") ? "cancel" : "approve";
            i.amount = num(amt.group(1));
            String ins = amt.group(2) == null ? "" : amt.group(2).replaceAll("\\s+", "");
            i.install = ins.equals("일시불") ? "" : ins;
            Matcher dt = SH_DT.matcher(t);
            if (dt.find()) { i.date = date(now, dt.group(1), dt.group(2)); i.time = time(dt.group(3), dt.group(4)); }
            else {
                i.date = String.format("%04d-%02d-%02d", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
                i.time = String.format("%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
                i.noDate = true;
            }
            Matcher pl = SH_PLACE.matcher(t);
            if (pl.find()) i.place = pl.group(1).trim();
            return ok(i);
        }
        m = IBK_SMS.matcher(t);
        if (m.find()) {
            Info i = new Info();
            i.company = "IBK"; i.card = m.group(1);
            i.kind = m.group(2).contains("취소") ? "cancel" : "approve";
            i.amount = num(m.group(3));
            i.install = install(m.group(4));
            i.date = date(now, m.group(5), m.group(6)); i.time = time(m.group(7), m.group(8));
            i.place = m.group(9).trim();
            return ok(i);
        }
        m = IBK_APP.matcher(t);
        if (m.find()) {
            Info i = new Info();
            i.company = "IBK"; i.card = m.group(5);
            i.kind = m.group(4).contains("취소") ? "cancel" : "approve";
            i.amount = num(m.group(2));
            i.install = install(m.group(3));
            i.date = String.format("%s-%02d-%02d", m.group(6), Integer.parseInt(m.group(7)), Integer.parseInt(m.group(8)));
            i.time = time(m.group(9), m.group(10));
            i.place = m.group(1).replaceAll("^.*알림\\s*", "").trim();
            return ok(i);
        }
        m = KBPAY.matcher(t);
        if (m.find()) {
            Info i = new Info();
            i.company = "KB"; i.card = m.group(1);
            i.date = date(now, m.group(2), m.group(3)); i.time = time(m.group(4), m.group(5));
            i.amount = num(m.group(6)); i.place = m.group(7).trim();
            i.kind = "취소".equals(m.group(8)) ? "cancel" : "approve";
            return ok(i);
        }
        m = WOORI.matcher(t);
        if (m.find()) {
            Info i = new Info();
            i.company = co(t, "우리"); i.card = m.group(3);
            i.kind = "취소".equals(m.group(2)) ? "cancel" : "approve";
            String ins = m.group(1) == null ? "" : m.group(1);
            i.install = ins.equals("일시불") ? "" : ins;
            i.date = date(now, m.group(4), m.group(5)); i.time = time(m.group(6), m.group(7));
            i.amount = num(m.group(8));
            i.place = m.group(9).replaceAll("\\.{2,}|…", "").trim();
            return ok(i);
        }
        m = WALLET.matcher(t);
        if (m.find()) {
            Info i = new Info();
            i.amount = num(m.group(1));
            i.kind = m.group(2).contains("취소") ? "cancel" : "approve";
            i.company = m.group(3).isEmpty() ? "" : co(m.group(3) + "카드", m.group(3).replaceAll("체크|신용", ""));
            i.place = m.group(4).trim();
            String ins = m.group(5) == null ? "" : m.group(5);
            i.install = ins.equals("일시불") ? "" : ins;
            i.date = String.format("%04d-%02d-%02d", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
            i.time = String.format("%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
            i.noDate = true;
            return ok(i);
        }
        m = SWALLET.matcher(t);
        if (m.find() && !t.contains("잔액")) {
            Info i = new Info();
            i.amount = num(m.group(1));
            i.kind = (m.group(2).contains("취소") || m.group(2).contains("환불")) ? "cancel" : "approve";
            String rest = m.group(3).trim();
            i.place = rest.replaceAll("\\s*\\((일시불|\\d+개월)\\)\\s*$", "").trim();
            for (String c : COMPANIES) if (rest.contains(c + "카드")) { i.company = c.equals("국민") ? "KB" : c; i.place = i.place.replace(c + "카드", "").replaceAll("^[\\s|·]+", "").trim(); break; }
            i.date = String.format("%04d-%02d-%02d", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
            i.time = String.format("%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
            i.noDate = true;
            return ok(i);
        }
        // 은행 입출금 (카드 승인 형식이 아닐 때만)
        if (t.contains("잔액") && (t.contains("입금") || t.contains("출금"))) {
            m = BANK_KB.matcher(t);
            if (m.find()) {
                Info i = new Info();
                i.date = date(now, m.group(1), m.group(2)); i.time = time(m.group(3), m.group(4));
                i.card = m.group(5); i.place = m.group(6).replaceAll("^.*님\\s*", "").trim();
                i.kind = m.group(7).contains("입금") ? "deposit" : "withdraw";
                String how = m.group(7).replace("입금", "").replace("출금", "");
                i.install = how;   // 스마트폰/전자금융 등 (메모용)
                i.amount = num(m.group(8));
                i.company = bank(t, pkg);
                return ok(i);
            }
            m = BANK_NH.matcher(t);
            if (m.find()) {
                Info i = new Info();
                i.kind = "입금".equals(m.group(1)) ? "deposit" : "withdraw";
                i.amount = num(m.group(2));
                i.date = date(now, m.group(3), m.group(4)); i.time = time(m.group(5), m.group(6));
                i.card = m.group(7); i.place = m.group(8).trim();
                i.company = bank(t, pkg);
                return ok(i);
            }
        }
        // 그 밖의 카드사: 승인/취소 + 금액 + 날짜가 모두 있을 때만
        boolean approve = t.contains("승인"), cancel = t.contains("취소");
        if (!(approve || cancel) || !(t.contains("카드") || t.contains("Pay") || t.contains("페이"))) return null;
        Matcher a = GENERIC_AMT.matcher(t), d = GENERIC_DT.matcher(t);
        if (!a.find() || !d.find()) return null;
        Info i = new Info();
        i.kind = cancel ? "cancel" : "approve";
        i.amount = num(a.group(1));
        i.date = date(now, d.group(1), d.group(2)); i.time = time(d.group(3), d.group(4));
        Matcher c = GENERIC_CARD.matcher(t);
        if (c.find()) i.card = c.group(1) != null ? c.group(1) : c.group(2);
        for (String co : COMPANIES) if (t.contains(co)) { i.company = co.equals("국민") ? "KB" : co; break; }
        return ok(i);
    }

    private static String install(String s) {
        String v = s == null ? "" : s.replaceAll("\\s+", "");
        return v.equals("일시불") ? "" : v;
    }

    private static String bank(String t, String pkg) {
        for (String b : BANKS) if (t.contains(b)) return b.equals("국민") || b.equals("KB국민") ? "KB" : (b.equals("NH") ? "농협" : b);
        String p = pkg == null ? "" : pkg.toLowerCase();
        if (p.contains("kbstar") || p.contains("kbank.kb")) return "KB";
        if (p.contains("nonghyup") || p.contains("nh.")) return "농협";
        if (p.contains("shinhan")) return "신한";
        if (p.contains("woori")) return "우리";
        if (p.contains("hana")) return "하나";
        if (p.contains("ibk")) return "기업";
        if (p.contains("kakaobank")) return "카카오뱅크";
        if (p.contains("toss")) return "토스뱅크";
        return "";
    }

    private static String co(String t, String def) {
        for (String c : COMPANIES) if (t.contains(c + "카드")) return c.equals("국민") ? "KB" : c;
        return def;
    }

    private static Info ok(Info i) { return i.amount > 0 && i.amount < 100000000L ? i : null; }
    private static long num(String s) { try { return Long.parseLong(s.replace(",", "")); } catch (Exception e) { return 0; } }
    private static String time(String h, String mi) { return String.format("%02d:%s", Integer.parseInt(h), mi); }
    private static String date(Calendar now, String mo, String d) {
        int y = now.get(Calendar.YEAR), M = Integer.parseInt(mo), D = Integer.parseInt(d);
        if (M > now.get(Calendar.MONTH) + 1 + 1) y -= 1; // 1월에 받은 12월 결제
        return String.format("%04d-%02d-%02d", y, M, D);
    }
}
