package uk.headlines.app;

final class EditionPosition {
    private EditionPosition() {}

    static int initialSeek(int checkpoint, int trim) {
        return Math.max(checkpoint, trim);
    }

    static String encode(String editionKey, String listeningId, int millis) {
        return millis + "|" + editionKey + "|" + listeningId;
    }

    static int restore(String saved, String editionKey, String listeningId, int duration) {
        if (saved == null) return 0;
        int separator = saved.indexOf('|');
        if (separator <= 0) return 0;
        try {
            int millis = Integer.parseInt(saved.substring(0, separator));
            return millis > 0 && millis < duration && saved.equals(encode(editionKey, listeningId, millis))
                ? millis : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
