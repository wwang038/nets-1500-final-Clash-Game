import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * GraphAlgorithms
 * ---------------
 * Provides BFS and DFS on the card co-occurrence graph built from deck2.
 *
 * BFS — Card Recommendation:
 *   Starting from the player's pre-selected cards, BFS traverses the
 *   co-occurrence graph. Layer 1 = direct frequent partners, layer 2 =
 *   indirect synergies. Returns ranked card suggestions for the player
 *   to complete their deck.
 *
 * DFS — Archetype Detection:
 *   Runs DFS with a minimum co-occurrence threshold to find connected
 *   components. Each component is a deck archetype cluster (e.g. X-Bow,
 *   LavaLoon, Hog Cycle). Labels the player's deck by its closest archetype.
 */
public class GraphAlgorithms {

    // Co-occurrence count between two cards (from deck2)
    static Map<String, Map<String, Integer>> coOccur = new HashMap<>();
    // All cards seen in deck2
    static Set<String> allCards = new HashSet<>();

    // -----------------------------------------------------------------------
    // Entry point — demo
    // -----------------------------------------------------------------------
    public static void main(String[] args) throws Exception {
        String cacheFile = args.length > 0 ? args[0] : "royale_cache_1777001451332.json";
        String json = new String(Files.readAllBytes(Paths.get(cacheFile)));

        buildGraph(json);
        System.out.println("Cards in graph: " + allCards.size());

        // Demo BFS: recommend cards given 4 pre-selected cards
        List<String> preSelected = Arrays.asList(
                "Hog Rider", "Musketeer", "Cannon", "Ice Spirit"
        );
        System.out.println("\n--- BFS Card Recommendations ---");
        System.out.println("Pre-selected: " + preSelected);
        List<String> recommendations = recommendCards(preSelected, 4);
        System.out.println("Recommended (top 4): " + recommendations);

        // Demo DFS: detect archetypes and label the deck
        System.out.println("\n--- DFS Archetype Detection ---");
        int threshold = 30; // minimum co-occurrences to consider connected
        Map<String, List<String>> archetypes = detectArchetypes(threshold);
        System.out.println("Archetypes found (threshold=" + threshold + "): "
                + archetypes.size());
        for (Map.Entry<String, List<String>> entry : archetypes.entrySet()) {
            if (entry.getValue().size() >= 4) { // only show meaningful clusters
                System.out.println("  Archetype [" + entry.getKey() + "]: "
                        + entry.getValue());
            }
        }

        List<String> fullDeck = Arrays.asList(
                "Hog Rider", "Musketeer", "Cannon", "Ice Spirit",
                "Fireball", "Skeletons", "Knight", "Tesla"
        );
        String archetype = labelDeck(fullDeck, archetypes);
        System.out.println("\nDeck archetype label: " + archetype);
    }

    // -----------------------------------------------------------------------
    // Build co-occurrence graph from deck2 entries
    // -----------------------------------------------------------------------
    static void buildGraph(String json) {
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
                allCards.addAll(cards);
                for (int i = 0; i < cards.size(); i++) {
                    for (int j = i + 1; j < cards.size(); j++) {
                        String a = cards.get(i), b = cards.get(j);
                        coOccur.computeIfAbsent(a, k -> new HashMap<>())
                                .merge(b, 1, Integer::sum);
                        coOccur.computeIfAbsent(b, k -> new HashMap<>())
                                .merge(a, 1, Integer::sum);
                    }
                }
            }
            search = arrEnd + 1;
        }
    }

    // -----------------------------------------------------------------------
    // BFS — Card Recommendation
    //
    // Starting from all pre-selected cards simultaneously (multi-source BFS),
    // traverse the co-occurrence graph. Score each unvisited card by:
    //   score = co_occur(card, source) for the source that first reaches it,
    //           weighted by 1 / BFS layer (closer = higher score)
    //
    // Returns the top N cards not already in the pre-selected list.
    // -----------------------------------------------------------------------
    public static List<String> recommendCards(List<String> preSelected, int topN) {
        // Track best score for each candidate card
        Map<String, Double> scores  = new HashMap<>();
        Set<String>         visited = new HashSet<>(preSelected);

        // Multi-source BFS: start from all pre-selected cards at once
        Queue<String> queue = new LinkedList<>(preSelected);
        Map<String, Integer> layer = new HashMap<>();
        for (String card : preSelected) layer.put(card, 0);

        while (!queue.isEmpty()) {
            String current     = queue.poll();
            int    currentLayer = layer.get(current);

            // Only expand up to 2 layers — beyond that, synergy is too weak
            if (currentLayer >= 2) continue;

            Map<String, Integer> neighbors = coOccur.getOrDefault(current, Collections.emptyMap());
            for (Map.Entry<String, Integer> entry : neighbors.entrySet()) {
                String neighbor = entry.getKey();
                int    count    = entry.getValue();

                if (!visited.contains(neighbor)) {
                    visited.add(neighbor);
                    layer.put(neighbor, currentLayer + 1);
                    queue.add(neighbor);
                }

                // Score = co-occurrence weighted by inverse layer distance
                // Layer 1 neighbors score full weight, layer 2 score half
                double weight = 1.0 / (currentLayer + 1);
                scores.merge(neighbor, count * weight, Double::sum);
            }
        }

        // Remove pre-selected cards from candidates
        for (String card : preSelected) scores.remove(card);

        // Sort by score descending and return top N
        List<Map.Entry<String, Double>> ranked = new ArrayList<>(scores.entrySet());
        ranked.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        List<String> result = new ArrayList<>();
        for (int i = 0; i < Math.min(topN, ranked.size()); i++) {
            result.add(ranked.get(i).getKey());
            System.out.printf("  [BFS layer %d] %-25s score=%.1f%n",
                    layer.getOrDefault(ranked.get(i).getKey(), -1),
                    ranked.get(i).getKey(),
                    ranked.get(i).getValue());
        }
        return result;
    }

    // -----------------------------------------------------------------------
    // DFS — Archetype Detection
    //
    // Only traverse edges where co_occur >= threshold.
    // Each connected component found = one deck archetype cluster.
    // Returns a map of archetype label → list of cards in that archetype.
    // The label is the highest-degree card in the component (most connected =
    // most representative of that archetype).
    // -----------------------------------------------------------------------
    public static Map<String, List<String>> detectArchetypes(int threshold) {
        Set<String>              visited    = new HashSet<>();
        Map<String, List<String>> archetypes = new LinkedHashMap<>();

        for (String start : allCards) {
            if (visited.contains(start)) continue;

            // DFS from this unvisited card
            List<String> component = new ArrayList<>();
            Deque<String> stack    = new ArrayDeque<>();
            stack.push(start);

            while (!stack.isEmpty()) {
                String card = stack.pop();
                if (visited.contains(card)) continue;
                visited.add(card);
                component.add(card);

                // Only follow edges above the threshold
                Map<String, Integer> neighbors =
                        coOccur.getOrDefault(card, Collections.emptyMap());
                for (Map.Entry<String, Integer> entry : neighbors.entrySet()) {
                    if (entry.getValue() >= threshold
                            && !visited.contains(entry.getKey())) {
                        stack.push(entry.getKey());
                    }
                }
            }

            // Label = highest-degree card in the component
            String label = component.stream()
                    .max(Comparator.comparingInt(c ->
                            coOccur.getOrDefault(c, Collections.emptyMap()).size()))
                    .orElse(start);

            archetypes.put(label, component);
        }
        return archetypes;
    }

    // -----------------------------------------------------------------------
    // Label a deck by its closest archetype
    //
    // For each archetype, count how many of the deck's cards appear in it.
    // The archetype with the most overlap wins.
    // -----------------------------------------------------------------------
    public static String labelDeck(List<String> deck,
                                   Map<String, List<String>> archetypes) {
        String bestLabel  = "Unknown";
        int    bestOverlap = 0;

        for (Map.Entry<String, List<String>> entry : archetypes.entrySet()) {
            Set<String> archetypeCards = new HashSet<>(entry.getValue());
            int overlap = 0;
            for (String card : deck) {
                if (archetypeCards.contains(card)) overlap++;
            }
            if (overlap > bestOverlap) {
                bestOverlap = overlap;
                bestLabel   = entry.getKey() + " archetype ("
                        + overlap + "/" + deck.size() + " cards match)";
            }
        }
        return bestLabel;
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
}