import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * CounterAnalyzer
 * ---------------
 * Builds a directed win-rate graph and computes betweenness centrality
 * on the deck2 co-occurrence graph to produce a counter score.
 *
 * Counter score formula:
 *   counter_score = Σ win_rate(your_card → opp_card) × betweenness(opp_card)
 *                   for all (your_card, opp_card) pairs, then normalized.
 *
 * Win rate:
 *   win_rate(A → B) = times A's deck beat B's deck / times A and B faced each other
 *   Aggregated across all games regardless of which side (deck1/deck2) each card was on.
 *
 * Betweenness:
 *   Computed on the deck2 co-occurrence graph (same graph as SynergyAnalyzer).
 *   Uses Brandes' algorithm (unweighted BFS version for simplicity).
 *   A high-betweenness card is a "connector" in the meta — harder to counter,
 *   so beating it is worth more in the score.
 *
 * Usage:
 *   javac CounterAnalyzer.java
 *   java CounterAnalyzer royale_cache.json
 */
public class CounterAnalyzer {

    // win_rate[A][B] = win_rate of A's deck against B's deck
    static Map<String, Map<String, Double>> winRate = new HashMap<>();

    // betweenness[card] = betweenness centrality score (normalized)
    static Map<String, Double> betweenness = new HashMap<>();

    // adjacency list for deck2 co-occurrence graph (for betweenness)
    static Map<String, Set<String>> adjList = new HashMap<>();

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------
    public static void main(String[] args) throws Exception {
        String cacheFile = args.length > 0 ? args[0] : "royale_cache_1777001451332.json";
        String json = new String(Files.readAllBytes(Paths.get(cacheFile)));

        buildWinRates(json);
        buildAdjacencyList(json);
        computeBetweenness();

        System.out.println("Cards with win-rate data : " + winRate.size());
        System.out.println("Cards with betweenness   : " + betweenness.size());

        // Top 10 highest betweenness cards in deck2
        System.out.println("\n--- Top 10 highest betweenness cards (deck2 graph) ---");
        List<Map.Entry<String, Double>> bList = new ArrayList<>(betweenness.entrySet());
        bList.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < Math.min(10, bList.size()); i++) {
            System.out.printf("  %-25s %.4f%n", bList.get(i).getKey(), bList.get(i).getValue());
        }

        // Demo counter score: your deck vs opponent deck from game 1
        System.out.println("\n--- Demo counter score ---");
        List<String> yourDeck = parseFirstDeck(json, "deck1");
        List<String> oppDeck  = parseFirstDeck(json, "deck2");
        System.out.println("Your deck : " + yourDeck);
        System.out.println("Opp deck  : " + oppDeck);
        double score = counterScore(yourDeck, oppDeck);
        System.out.printf("Counter score: %.4f%n", score);
    }

    // -----------------------------------------------------------------------
    // Build win-rate map from all games
    //
    // For every card A in the winning deck and every card B in the losing deck:
    //   wins[A][B]++
    //   total[A][B]++  and  total[B][A]++
    //
    // win_rate(A→B) = wins[A][B] / total[A][B]
    // -----------------------------------------------------------------------
    static void buildWinRates(String json) {
        Map<String, Map<String, Integer>> wins  = new HashMap<>();
        Map<String, Map<String, Integer>> total = new HashMap<>();

        int search = 0;
        while (true) {
            // Find next game object
            int d1Idx = json.indexOf("\"deck1\":", search);
            if (d1Idx == -1) break;

            // Parse deck1
            int d1Start = json.indexOf("[", d1Idx);
            int d1End   = json.indexOf("]", d1Start);
            List<String> deck1 = parseCardArray(json.substring(d1Start, d1End + 1));

            // Parse deck2
            int d2Idx   = json.indexOf("\"deck2\":", d1End);
            int d2Start = json.indexOf("[", d2Idx);
            int d2End   = json.indexOf("]", d2Start);
            List<String> deck2 = parseCardArray(json.substring(d2Start, d2End + 1));

            // Parse winner
            int wIdx    = json.indexOf("\"winner\":", d2End);
            int wStart  = wIdx + "\"winner\":".length();
            int wEnd    = json.indexOf("}", wStart);
            int winner  = Integer.parseInt(json.substring(wStart, wEnd).trim());
            // winner=0 → deck1 won, winner=1 → deck2 won

            List<String> winDeck  = (winner == 0) ? deck1 : deck2;
            List<String> loseDeck = (winner == 0) ? deck2 : deck1;

            // Update wins and totals for all cross-deck card pairs
            for (String w : winDeck) {
                for (String l : loseDeck) {
                    // w beat l
                    wins.computeIfAbsent(w, k -> new HashMap<>()).merge(l, 1, Integer::sum);
                    total.computeIfAbsent(w, k -> new HashMap<>()).merge(l, 1, Integer::sum);
                    total.computeIfAbsent(l, k -> new HashMap<>()).merge(w, 1, Integer::sum);
                }
            }

            search = wEnd + 1;
        }

        // Compute win rates
        for (String a : total.keySet()) {
            winRate.put(a, new HashMap<>());
            for (String b : total.get(a).keySet()) {
                int w = wins.getOrDefault(a, Collections.emptyMap()).getOrDefault(b, 0);
                int t = total.get(a).get(b);
                winRate.get(a).put(b, t > 0 ? (double) w / t : 0.0);
            }
        }
    }

    // -----------------------------------------------------------------------
    // Build adjacency list from deck2 co-occurrences (for betweenness)
    // -----------------------------------------------------------------------
    static void buildAdjacencyList(String json) {
        int search = 0;
        String marker = "\"deck2\":";
        while (true) {
            int idx = json.indexOf(marker, search);
            if (idx == -1) break;
            int arrStart = json.indexOf("[", idx);
            int arrEnd   = json.indexOf("]", arrStart);
            List<String> cards = parseCardArray(json.substring(arrStart, arrEnd + 1));
            if (cards.size() == 8) {
                for (String card : cards) {
                    adjList.computeIfAbsent(card, k -> new HashSet<>());
                }
                for (int i = 0; i < cards.size(); i++) {
                    for (int j = i + 1; j < cards.size(); j++) {
                        adjList.get(cards.get(i)).add(cards.get(j));
                        adjList.get(cards.get(j)).add(cards.get(i));
                    }
                }
            }
            search = arrEnd + 1;
        }
    }

    // -----------------------------------------------------------------------
    // Brandes' algorithm for betweenness centrality (unweighted BFS)
    //
    // For each source node s:
    //   BFS to find shortest paths and count them
    //   Back-propagate dependency scores
    //
    // Normalized by (n-1)(n-2) so scores are in [0,1]
    // -----------------------------------------------------------------------
    static void computeBetweenness() {
        List<String> nodes = new ArrayList<>(adjList.keySet());
        int n = nodes.size();
        Map<String, Double> cb = new HashMap<>();
        for (String node : nodes) cb.put(node, 0.0);

        for (String s : nodes) {
            // Stack of nodes in order of non-increasing distance from s
            Deque<String> stack = new ArrayDeque<>();
            // Predecessors of w on shortest paths from s
            Map<String, List<String>> pred = new HashMap<>();
            for (String node : nodes) pred.put(node, new ArrayList<>());
            // Number of shortest paths from s to each node
            Map<String, Double> sigma = new HashMap<>();
            for (String node : nodes) sigma.put(node, 0.0);
            sigma.put(s, 1.0);
            // Distance from s
            Map<String, Integer> dist = new HashMap<>();
            for (String node : nodes) dist.put(node, -1);
            dist.put(s, 0);

            // BFS
            Queue<String> queue = new LinkedList<>();
            queue.add(s);
            while (!queue.isEmpty()) {
                String v = queue.poll();
                stack.push(v);
                for (String w : adjList.getOrDefault(v, Collections.emptySet())) {
                    // First time visiting w?
                    if (dist.get(w) < 0) {
                        queue.add(w);
                        dist.put(w, dist.get(v) + 1);
                    }
                    // Is this a shortest path to w via v?
                    if (dist.get(w) == dist.get(v) + 1) {
                        sigma.put(w, sigma.get(w) + sigma.get(v));
                        pred.get(w).add(v);
                    }
                }
            }

            // Back-propagation of dependencies
            Map<String, Double> delta = new HashMap<>();
            for (String node : nodes) delta.put(node, 0.0);
            while (!stack.isEmpty()) {
                String w = stack.pop();
                for (String v : pred.get(w)) {
                    double contribution = (sigma.get(v) / sigma.get(w)) * (1.0 + delta.get(w));
                    delta.put(v, delta.get(v) + contribution);
                }
                if (!w.equals(s)) {
                    cb.put(w, cb.get(w) + delta.get(w));
                }
            }
        }

        // Normalize by (n-1)(n-2) for undirected graph
        double norm = (n > 2) ? (n - 1.0) * (n - 2.0) : 1.0;
        for (String node : nodes) {
            betweenness.put(node, cb.get(node) / norm);
        }
    }

    // -----------------------------------------------------------------------
    // Counter score: how well yourDeck counters oppDeck
    //
    //   counter_score = Σ win_rate(your_card → opp_card) × betweenness(opp_card)
    //                   normalized to [0,1]
    // -----------------------------------------------------------------------
    public static double counterScore(List<String> yourDeck, List<String> oppDeck) {
        double total = 0.0;
        double maxPossible = 0.0;

        for (String yours : yourDeck) {
            for (String theirs : oppDeck) {
                double wr = winRate
                        .getOrDefault(yours, Collections.emptyMap())
                        .getOrDefault(theirs, 0.5); // default 0.5 if unseen
                double bw = betweenness.getOrDefault(theirs, 0.0);
                total += wr * bw;
                maxPossible += bw; // max if win_rate were 1.0
            }
        }

        return maxPossible > 0 ? total / maxPossible : 0.5;
    }

    // -----------------------------------------------------------------------
    // Parse a JSON string array ["Card A","Card B",...] into a List
    // -----------------------------------------------------------------------
    static List<String> parseCardArray(String arr) {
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
        return cards;
    }

    // -----------------------------------------------------------------------
    // Parse the first deck1 or deck2 from the cache for demo
    // -----------------------------------------------------------------------
    static List<String> parseFirstDeck(String json, String key) {
        int idx      = json.indexOf("\"" + key + "\":");
        int arrStart = json.indexOf("[", idx);
        int arrEnd   = json.indexOf("]", arrStart);
        return parseCardArray(json.substring(arrStart, arrEnd + 1));
    }
}