package dev.sablelife.module;

import java.util.Locale;

/** Literal matching. Address resolution always runs before the body match. */
final class ChatMatch {
    private static String body(String text,String call,boolean fold) {
        int i=call.length();
        if (i==0 || text.length()<=i || !text.regionMatches(fold,0,call,0,i)) return "";
        char separator=text.charAt(i);
        if (separator!=',' && separator!='，' && !Character.isWhitespace(separator)) return "";
        return text.substring(i+1).strip();
    }

    static boolean test(String text, String call, boolean all, ChatRules.Row row) {
        if (!row.enabled() || row.keyword().isBlank() || call!=null && call.isBlank()) return false;
        boolean fold=row.ignoreCase();
        String message=call==null ? text : body(text,call,fold);
        if (all) {
            String broadcast=body(text,"All",fold);
            if (broadcast.isEmpty()) broadcast=body(text,"全体",fold);
            if (!broadcast.isEmpty() && (call==null || message.isEmpty())) message=broadcast;
        }
        if (message.isEmpty()) return false;
        String keyword=row.keyword();
        if (fold) {
            message=message.toLowerCase(Locale.ROOT);
            keyword=keyword.toLowerCase(Locale.ROOT);
        }
        return switch(row.match()) {
            case 0 -> message.equals(keyword);
            case 1 -> message.startsWith(keyword);
            case 2 -> message.contains(keyword);
            default -> false;
        };
    }
    private ChatMatch(){}
}
