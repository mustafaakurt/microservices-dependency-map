package com.depmap.merge;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Endpoint adını {@code servis METOT /yol} kanonik biçimine çevirir (Mimari bölüm 4.5). Feign
 * yolu ({@code /accounts/{accountId}/}) ile trace'teki {@code http.route} ({@code /accounts/{id}})
 * böylece aynı Endpoint düğümünde buluşur.
 */
public final class EndpointNormalizer {

    // Değişken adı kaynağa göre değişir (Feign parametresi, controller parametresi); şablonu ayırt etmez.
    private static final String VARIABLE = "{id}";
    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{[^/]*}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern SLASHES = Pattern.compile("/{2,}");

    private EndpointNormalizer() {
    }

    /** Ayrıştırılamayan ad (üç parça değilse) yalnızca kırpılarak döner. */
    public static String normalize(String endpointName, Map<String, String> aliases) {
        String trimmed = endpointName.trim();
        String[] parts = WHITESPACE.split(trimmed);
        if (parts.length != 3) {
            return trimmed;
        }
        String service = aliases.getOrDefault(parts[0], parts[0]);
        String method = parts[1].toUpperCase(Locale.ROOT);
        return service + " " + method + " " + normalizePath(parts[2]);
    }

    /** Yol değişkenlerini {@code {id}}'ye çevirir; sorgu dizgisini, çift ve sondaki eğik çizgiyi atar. */
    public static String normalizePath(String rawPath) {
        String path = rawPath;
        int cut = indexOfAny(path, '?', '#');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        path = PATH_VARIABLE.matcher(path).replaceAll(Matcher.quoteReplacement(VARIABLE));
        path = SLASHES.matcher("/" + path).replaceAll("/");
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static int indexOfAny(String s, char a, char b) {
        int ia = s.indexOf(a);
        int ib = s.indexOf(b);
        if (ia < 0) {
            return ib;
        }
        return ib < 0 ? ia : Math.min(ia, ib);
    }
}
