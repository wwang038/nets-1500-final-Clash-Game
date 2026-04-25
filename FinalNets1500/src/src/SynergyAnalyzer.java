import java.nio.file.*;
import java.util.*;

/**
 * SynergyAnalyzer
 * ---------------
 * Builds a co-occurrence graph from deck2 (opponent decks) in the cache,
 * then computes synergy scores using neighborhood overlap (Jaccard similarity).
 *
 * Synergy formula (from course):
 *   overlap(A,B) = co_occur(A,B) / (appear(A) + appear(B) - co_occur(A,B))
 *
 * Deck synergy score = average overlap across all 8C2 = 28 pairs.
 *
 * Usage:
 *   javac SynergyAnalyzer.java
 *   java SynergyAnalyzer royale_cache.json
 */
public class SynergyAnalyzer {

    // co_occur.get("A|B") = times A and B appeared in the same deck2
    static Map<String, Integer> coOccur = new HashMap<>();
    // appear.get("A")     = times A appeared in any deck2
    static Map<String, Integer> appear  = new HashMap<>();

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------
    public static void main(String[] args) throws Exception {
        String cacheFile = args.length > 0 ? args[0] : "royale_cache_1777001451332.json";
        String json = new String(Files.readAllBytes(Paths.get(cacheFile)));

        buildGraphs(json);

        System.out.println("Unique cards : " + appear.size());
        System.out.println("Unique pairs : " + coOccur.size());

        // Demo: score first 5 deck2s from the cache
        System.out.println("\n--- Example synergy scores (deck2) ---");
        List<List<String>> decks = parseDeck2s(json, 5);
        for (int i = 0; i < decks.size(); i++) {
            List<String> deck = decks.get(i);
            double score = synergyScore(deck);
            System.out.printf("Game %d: %s%n", i + 1, deck);
            System.out.printf("  Synergy score: %.4f%n%n", score);
        }

        // Top 10 most synergistic pairs
        System.out.println("--- Top 10 most synergistic card pairs ---");
        List<double[]> pairScores = new ArrayList<>();
        for (String key : coOccur.keySet()) {
            String[] parts = key.split("\\|");
            double ov = overlap(parts[0], parts[1]);
            pairScores.add(new double[]{ov, key.hashCode()}); // store score + key ref
        }

        // Re-compute properly with card names
        List<String[]> ranked = new ArrayList<>();
        for (String key : coOccur.keySet()) {
            String[] parts = key.split("\\|");
            double ov = overlap(parts[0], parts[1]);
            ranked.add(new String[]{
                    String.format("%.4f", ov), parts[0], parts[1],
                    String.valueOf(coOccur.get(key)),
                    String.valueOf(appear.get(parts[0])),
                    String.valueOf(appear.get(parts[1]))
            });
        }
        ranked.sort((a, b) -> Double.compare(
                Double.parseDouble(b[0]), Double.parseDouble(a[0])));
        for (int i = 0; i < Math.min(10, ranked.size()); i++) {
            String[] r = ranked.get(i);
            System.out.printf("  %s + %s: %s  (co-occur=%s, a=%s, b=%s)%n",
                    r[1], r[2], r[0], r[3], r[4], r[5]);
        }
    }

    // -----------------------------------------------------------------------
    // Build co-occurrence and appearance maps from deck2 entries
    // -----------------------------------------------------------------------
    static void buildGraphs(String json) {
        // Find each deck2 array in the JSON
        int search = 0;
        String marker = "\"deck2\":";
        while (true) {
            int idx = json.indexOf(marker, search);
            if (idx == -1) break;
            int arrStart = json.indexOf("[", idx);
            int arrEnd   = json.indexOf("]", arrStart);
            if (arrStart == -1 || arrEnd == -1) break;

            List<String> cards = parseCardArray(json.substring(arrStart, arrEnd + 1));
            if (cards.size() == 8) {
                // Update appearance counts
                for (String card : cards) {
                    appear.merge(card, 1, Integer::sum);
                }
                // Update co-occurrence counts for all pairs
                Collections.sort(cards);
                for (int i = 0; i < cards.size(); i++) {
                    for (int j = i + 1; j < cards.size(); j++) {
                        String key = cards.get(i) + "|" + cards.get(j);
                        coOccur.merge(key, 1, Integer::sum);
                    }
                }
            }
            search = arrEnd + 1;
        }
    }

    // -----------------------------------------------------------------------
    // Neighborhood overlap (Jaccard similarity) between two cards
    //
    //   overlap(A,B) = co_occur(A,B) / (appear(A) + appear(B) - co_occur(A,B))
    // -----------------------------------------------------------------------
    public static double overlap(String a, String b) {
        String key = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
        int num = coOccur.getOrDefault(key, 0);
        int aCount = appear.getOrDefault(a, 0);
        int bCount = appear.getOrDefault(b, 0);
        int den = aCount + bCount - num;
        return den > 0 ? (double) num / den : 0.0;
    }

    // -----------------------------------------------------------------------
    // Synergy score for an 8-card deck
    //
    //   synergy = average overlap across all 8C2 = 28 pairs
    // -----------------------------------------------------------------------
    public static double synergyScore(List<String> deck) {
        double total = 0.0;
        int count = 0;
        for (int i = 0; i < deck.size(); i++) {
            for (int j = i + 1; j < deck.size(); j++) {
                total += overlap(deck.get(i), deck.get(j));
                count++;
            }
        }
        return count > 0 ? total / count : 0.0;
    }

    // -----------------------------------------------------------------------
    // Parse a JSON string array like ["Card A","Card B",...] into a List
    // -----------------------------------------------------------------------
    static List<String> parseCardArray(String arr) {
        List<String> cards = new ArrayList<>();
        String marker = "\"";
        int search = 0;
        while (true) {
            int start = arr.indexOf(marker, search);
            if (start == -1) break;
            int end = arr.indexOf("\"", start + 1);
            if (end == -1) break;
            String card = arr.substring(start + 1, end);
            if (!card.isEmpty()) cards.add(card);
            search = end + 1;
        }
        return cards;
    }

    // -----------------------------------------------------------------------
    // Parse the first N deck2 arrays from the cache for demo output
    // -----------------------------------------------------------------------
    static List<List<String>> parseDeck2s(String json, int limit) {
        List<List<String>> decks = new ArrayList<>();
        int search = 0;
        String marker = "\"deck2\":";
        while (decks.size() < limit) {
            int idx = json.indexOf(marker, search);
            if (idx == -1) break;
            int arrStart = json.indexOf("[", idx);
            int arrEnd   = json.indexOf("]", arrStart);
            if (arrStart == -1 || arrEnd == -1) break;
            List<String> cards = parseCardArray(json.substring(arrStart, arrEnd + 1));
            if (cards.size() == 8) decks.add(cards);
            search = arrEnd + 1;
        }
        return decks;
    }
}