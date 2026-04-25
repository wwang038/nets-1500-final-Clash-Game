import java.nio.file.*;
import java.util.*;

/**
 * HyperparameterTuner
 * -------------------
 * Linear search over the synergy scale coefficient to maximize
 * prediction accuracy across all games in the cache.
 *
 * For each candidate alpha in [0.0, 10.0] with step 0.05:
 *   total_score(deck) = alpha * synergy_score(deck) + counter_score(deck, opp)
 *   predict: whichever deck has higher total_score wins
 *   accuracy = correct predictions / total games
 *
 * Prints the best alpha and its accuracy.
 *
 * Usage:
 *   javac HyperparameterTuner.java
 *   java HyperparameterTuner royale_cache.json
 */
public class HyperparameterTuner {

    // Co-occurrence: key = "A|B", value = count
    static Map<String, Integer> coOccur = new HashMap<>();
    // Appearance count per card
    static Map<String, Integer> appear  = new HashMap<>();
    // Win counts: wins.get("A|B") = times A's deck beat B's deck
    static Map<String, Integer> wins    = new HashMap<>();
    // Total matchups: total.get("A|B") = times A and B faced each other
    static Map<String, Integer> total   = new HashMap<>();
    // Betweenness centrality per card
    static Map<String, Double>  betweenness = new HashMap<>();
    // Adjacency list for betweenness (deck2 co-occur graph)
    static Map<String, Set<String>> adj = new HashMap<>();

    // Parsed games: each int[] = {winner}, each List<String>[] = {deck1, deck2}
    static List<String[][]> games = new ArrayList<>();

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------
    public static void main(String[] args) throws Exception {
        String cacheFile = args.length > 0 ? args[0] : "royale_cache_1777001451332.json";
        String json = new String(Files.readAllBytes(Paths.get(cacheFile)));

        System.out.println("Parsing games...");
        parseGames(json);
        System.out.println("Games loaded: " + games.size());

        System.out.println("Building synergy graph (deck2)...");
        buildSynergyGraph();

        System.out.println("Building win-rate graph (all games)...");
        buildWinRates();

        System.out.println("Building adjacency list (deck2)...");
        buildAdjList();

        System.out.println("Computing betweenness centrality...");
        computeBetweenness();
        System.out.println("Betweenness done.");

        // Pre-compute synergy and counter scores for all games
        System.out.println("Pre-computing scores for all games...");
        int n = games.size();
        double[] synScores1 = new double[n];
        double[] synScores2 = new double[n];
        double[] ctrScores1 = new double[n];
        double[] ctrScores2 = new double[n];
        int[]    winners    = new int[n];

        for (int i = 0; i < n; i++) {
            String[] deck1   = games.get(i)[0];
            String[] deck2   = games.get(i)[1];
            winners[i]       = Integer.parseInt(games.get(i)[2][0]);
            synScores1[i]    = synergyScore(deck1);
            synScores2[i]    = synergyScore(deck2);
            ctrScores1[i]    = counterScore(deck1, deck2);
            ctrScores2[i]    = counterScore(deck2, deck1);
        }
        System.out.println("Pre-computation done.\n");

        // -----------------------------------------------------------------------
        // Linear search over alpha (synergy coefficient)
        // total_score = alpha * synergy + counter
        // No division needed — we just compare which is higher
        // -----------------------------------------------------------------------
        double bestAlpha    = 0.0;
        int    bestCorrect  = 0;
        double step         = 0.05;
        double alphaMin     = 0.0;
        double alphaMax     = 10.0;

        System.out.println("Running linear search...");
        System.out.printf("%-10s %-10s %-10s%n", "Alpha", "Correct", "Accuracy");
        System.out.println("-".repeat(32));

        for (double alpha = alphaMin; alpha <= alphaMax + 1e-9; alpha += step) {
            int correct = 0;
            int tied    = 0;

            for (int i = 0; i < n; i++) {
                double score1 = alpha * synScores1[i] + ctrScores1[i];
                double score2 = alpha * synScores2[i] + ctrScores2[i];

                int predicted;
                if (score1 > score2)       predicted = 0;
                else if (score2 > score1)  predicted = 1;
                else { tied++; continue; }

                if (predicted == winners[i]) correct++;
            }

            int evaluated = n - tied;
            double accuracy = evaluated > 0 ? (double) correct / evaluated * 100 : 0;

            System.out.printf("%-10.2f %-10d %.2f%%%n", alpha, correct, accuracy);

            if (correct > bestCorrect) {
                bestCorrect = correct;
                bestAlpha   = alpha;
            }
        }

        int bestEvaluated = n; // approximate, ties are few
        double bestAccuracy = (double) bestCorrect / bestEvaluated * 100;

        System.out.println("\n" + "=".repeat(40));
        System.out.printf("  Best alpha    : %.2f%n", bestAlpha);
        System.out.printf("  Best correct  : %d / %d%n", bestCorrect, n);
        System.out.printf("  Best accuracy : %.2f%%%n", bestAccuracy);
        System.out.println("=".repeat(40));
        System.out.printf("%nUse in final evaluator:%n");
        System.out.printf("  total_score = %.2f * synergy_score + counter_score%n", bestAlpha);
    }

    // -----------------------------------------------------------------------
    // Parse all games from JSON into games list
    // Each entry: [deck1 cards[], deck2 cards[], [winner string]]
    // -----------------------------------------------------------------------
    static void parseGames(String json) {
        int search = 0;
        while (true) {
            int d1Idx = json.indexOf("\"deck1\":", search);
            if (d1Idx == -1) break;

            int d1Start = json.indexOf("[", d1Idx);
            int d1End   = json.indexOf("]", d1Start);
            String[] deck1 = parseCardArray(json.substring(d1Start, d1End + 1));

            int d2Idx   = json.indexOf("\"deck2\":", d1End);
            int d2Start = json.indexOf("[", d2Idx);
            int d2End   = json.indexOf("]", d2Start);
            String[] deck2 = parseCardArray(json.substring(d2Start, d2End + 1));

            int wIdx   = json.indexOf("\"winner\":", d2End);
            int wStart = wIdx + "\"winner\":".length();
            int wEnd   = json.indexOf("}", wStart);
            String winner = json.substring(wStart, wEnd).trim();

            if (deck1.length == 8 && deck2.length == 8) {
                games.add(new String[][]{ deck1, deck2, { winner } });
            }
            search = wEnd + 1;
        }
    }

    // -----------------------------------------------------------------------
    // Build co-occurrence and appearance maps from deck2
    // -----------------------------------------------------------------------
    static void buildSynergyGraph() {
        for (String[][] game : games) {
            String[] deck = game[1]; // deck2 only
            Arrays.sort(deck);
            for (String card : deck) {
                appear.merge(card, 1, Integer::sum);
            }
            for (int i = 0; i < deck.length; i++) {
                for (int j = i + 1; j < deck.length; j++) {
                    String key = deck[i] + "|" + deck[j];
                    coOccur.merge(key, 1, Integer::sum);
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Build win-rate maps from all games
    // -----------------------------------------------------------------------
    static void buildWinRates() {
        for (String[][] game : games) {
            String[] deck1  = game[0];
            String[] deck2  = game[1];
            int      winner = Integer.parseInt(game[2][0]);

            String[] winDeck  = (winner == 0) ? deck1 : deck2;
            String[] loseDeck = (winner == 0) ? deck2 : deck1;

            for (String w : winDeck) {
                for (String l : loseDeck) {
                    wins.merge(w + "|" + l, 1, Integer::sum);
                    total.merge(w + "|" + l, 1, Integer::sum);
                    total.merge(l + "|" + w, 1, Integer::sum);
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Build adjacency list from deck2 for betweenness
    // -----------------------------------------------------------------------
    static void buildAdjList() {
        for (String[][] game : games) {
            String[] deck = game[1]; // deck2 only
            for (int i = 0; i < deck.length; i++) {
                for (int j = i + 1; j < deck.length; j++) {
                    adj.computeIfAbsent(deck[i], k -> new HashSet<>()).add(deck[j]);
                    adj.computeIfAbsent(deck[j], k -> new HashSet<>()).add(deck[i]);
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Brandes betweenness centrality (BFS-based)
    // -----------------------------------------------------------------------
    static void computeBetweenness() {
        List<String> nodes = new ArrayList<>(adj.keySet());
        int n = nodes.size();
        Map<String, Double> cb = new HashMap<>();
        for (String node : nodes) cb.put(node, 0.0);

        for (String s : nodes) {
            Deque<String>            stack = new ArrayDeque<>();
            Map<String, List<String>> pred = new HashMap<>();
            Map<String, Double>      sigma = new HashMap<>();
            Map<String, Integer>      dist = new HashMap<>();
            for (String v : nodes) {
                pred.put(v, new ArrayList<>());
                sigma.put(v, 0.0);
                dist.put(v, -1);
            }
            sigma.put(s, 1.0);
            dist.put(s, 0);

            Queue<String> queue = new LinkedList<>();
            queue.add(s);
            while (!queue.isEmpty()) {
                String v = queue.poll();
                stack.push(v);
                for (String w : adj.getOrDefault(v, Collections.emptySet())) {
                    if (dist.get(w) < 0) {
                        queue.add(w);
                        dist.put(w, dist.get(v) + 1);
                    }
                    if (dist.get(w) == dist.get(v) + 1) {
                        sigma.put(w, sigma.get(w) + sigma.get(v));
                        pred.get(w).add(v);
                    }
                }
            }

            Map<String, Double> delta = new HashMap<>();
            for (String v : nodes) delta.put(v, 0.0);
            while (!stack.isEmpty()) {
                String w = stack.pop();
                for (String v : pred.get(w)) {
                    double c = (sigma.get(v) / sigma.get(w)) * (1.0 + delta.get(w));
                    delta.put(v, delta.get(v) + c);
                }
                if (!w.equals(s)) cb.put(w, cb.get(w) + delta.get(w));
            }
        }

        double norm = n > 2 ? (n - 1.0) * (n - 2.0) : 1.0;
        for (String v : nodes) betweenness.put(v, cb.get(v) / norm);
    }

    // -----------------------------------------------------------------------
    // Neighborhood overlap (Jaccard) between two cards
    // -----------------------------------------------------------------------
    static double overlap(String a, String b) {
        String key = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
        int num = coOccur.getOrDefault(key, 0);
        int aCount = appear.getOrDefault(a, 0);
        int bCount = appear.getOrDefault(b, 0);
        int den = aCount + bCount - num;
        return den > 0 ? (double) num / den : 0.0;
    }

    // -----------------------------------------------------------------------
    // Synergy score for a deck
    // -----------------------------------------------------------------------
    static double synergyScore(String[] deck) {
        double total = 0.0;
        int count = 0;
        for (int i = 0; i < deck.length; i++) {
            for (int j = i + 1; j < deck.length; j++) {
                total += overlap(deck[i], deck[j]);
                count++;
            }
        }
        return count > 0 ? total / count : 0.0;
    }

    // -----------------------------------------------------------------------
    // Counter score: yourDeck vs oppDeck
    // -----------------------------------------------------------------------
    static double counterScore(String[] yourDeck, String[] oppDeck) {
        double totalScore  = 0.0;
        double maxPossible = 0.0;
        for (String yours : yourDeck) {
            for (String theirs : oppDeck) {
                String key = yours + "|" + theirs;
                int w = wins.getOrDefault(key, 0);
                int t = HyperparameterTuner.total.getOrDefault(key, 0);
                double wr = t > 0 ? (double) w / t : 0.5;
                double bw = betweenness.getOrDefault(theirs, 0.0);
                totalScore  += wr * bw;
                maxPossible += bw;
            }
        }
        return maxPossible > 0 ? totalScore / maxPossible : 0.5;
    }

    // -----------------------------------------------------------------------
    // Parse a JSON card array into a String[]
    // -----------------------------------------------------------------------
    static String[] parseCardArray(String arr) {
        List<String> cards = new ArrayList<>();
        int search = 0;
        while (true) {
            int start = arr.indexOf("\"", search);
            if (start == -1) break;
            int end = arr.indexOf("\"", start + 1);
            if (end == -1) break;
            String card = arr.substring(start + 1, end);
            if (!card.isEmpty()) cards.add(card);
            search = end + 1;
        }
        return cards.toArray(new String[0]);
    }
}