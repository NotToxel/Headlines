package uk.headlines.app;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Recent observations, one per distinct edition. No recording, URL or transcript is retained. */
final class ScanHistory {
    static final int LIMIT = 10;

    static String record(String history, String identity, boolean checkedAds, boolean matched,
                         boolean possible, boolean intro, boolean outro) {
        String key = UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
        String flags = (checkedAds ? matched ? "M" : possible ? "P" : "-" : "?")
            + (intro ? "I" : "-") + (outro ? "O" : "-");
        StringBuilder rows = new StringBuilder(key).append(flags);
        int count = 1;
        for (String row : history.split(",")) {
            if (row.length() != 39 || row.startsWith(key)) continue;
            rows.append(',').append(row);
            if (++count == LIMIT) break;
        }
        return rows.toString();
    }

    record Summary(int editions, int checked, int matched, int possible, int intros, int outros) {
        boolean consistent(int hits) { return editions >= 3 && hits * 4 >= editions * 3; }
    }

    static Summary summary(String history) {
        int editions = 0, checked = 0, matched = 0, possible = 0, intros = 0, outros = 0;
        for (String row : history.split(",")) {
            if (row.length() != 39) continue;
            editions++;
            if (row.charAt(36) != '?') checked++;
            if (row.charAt(36) == 'M') matched++;
            if (row.charAt(36) == 'P') possible++;
            if (row.charAt(37) == 'I') intros++;
            if (row.charAt(38) == 'O') outros++;
        }
        return new Summary(editions, checked, matched, possible, intros, outros);
    }
}
