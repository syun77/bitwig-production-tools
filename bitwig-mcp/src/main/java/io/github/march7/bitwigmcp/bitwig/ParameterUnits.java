package io.github.march7.bitwigmcp.bitwig;

import java.util.Locale;
import java.util.regex.Pattern;
import java.math.BigDecimal;

final class ParameterUnits {
    private static final String DECIMAL="[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)";
    private static final Pattern VALUE=Pattern.compile("("+DECIMAL+")\\s*(ms|s|khz|hz|db|%|ct|st)",Pattern.CASE_INSENSITIVE);
    private static final Pattern RATIO=Pattern.compile("("+DECIMAL+")\\s*:\\s*("+DECIMAL+")");

    static String input(String raw,String current) {
        String s=raw.trim();
        var ratio=RATIO.matcher(s);
        if(ratio.matches() && current.contains(":") && Double.parseDouble(ratio.group(1))>0
            && Double.parseDouble(ratio.group(2))>0) return ratio.group(1)+":"+ratio.group(2);
        var m=VALUE.matcher(s);
        if(m.matches()) {
            var n=new BigDecimal(m.group(1));
            String unit=m.group(2).toLowerCase(Locale.ROOT);
            String label=current.trim().toLowerCase(Locale.ROOT);
            if((unit.equals("ms") || unit.equals("s")) && label.matches(".*(?:\\d|\\s)m?s"))
                return (unit.equals("ms")?n.movePointLeft(3):n).toPlainString()+" s";
            if((unit.equals("hz") || unit.equals("khz")) && label.endsWith("hz"))
                return (unit.equals("khz")?n.movePointRight(3):n).toPlainString()+" Hz";
            if(label.endsWith(unit) && !unit.equals("s"))
                return n.toPlainString()+" "+(unit.equals("db")?"dB":unit);
        }
        throw MixSession.invalid("Expected an explicit unit matching "+current+", got "+raw);
    }
}
