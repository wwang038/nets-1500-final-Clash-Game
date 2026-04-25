import java.io.InputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.net.URI;
import java.net.URLConnection;
import java.util.Scanner;
import java.util.ArrayList;
import java.util.List;

/**
 * Clash Royale Battle Scraper — Official API edition
 * ----------------------------------------------------
 * 1. Fetch top ranked Path of Legend players from:
 *      GET /locations/global/pathoflegend/players?limit=200
 *    These are the highest ELO ladder players in the world.
 * 2. For each player, fetch their battlelog:
 *      GET /players/{tag}/battlelog
 * 3. Filter to only ranked 1v1 Ladder battles (type=PvP, gameMode=Ladder)
 * 4. Determine winner from trophyChange (positive = team won)
 * 5. Save to timestamped JSON cache
 *
 * Compile & run:
 *   javac Scraper.java
 *   java Scraper
 *   java Scraper 500
 *   java Scraper 1000 my_cache.json
 */
public class Scraper {

    static final String BASE           = "https://api.clashroyale.com/v1";
    static final String TOKEN          = "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiIsImtpZCI6IjI4YTMxOGY3LTAwMDAtYTFlYi03ZmExLTJjNzQzM2M2Y2NhNSJ9.eyJpc3MiOiJzdXBlcmNlbGwiLCJhdWQiOiJzdXBlcmNlbGw6Z2FtZWFwaSIsImp0aSI6ImU0YjY2ZDY0LThlMzMtNDBiMy04NWFiLWJjZWRiMTg4NTYwMCIsImlhdCI6MTc3Njk5NDY3OCwic3ViIjoiZGV2ZWxvcGVyLzRhZmY2YTY0LWZkOWYtYTVjMi1iMDk2LWNmY2MwZDNiMWQ0MiIsInNjb3BlcyI6WyJyb3lhbGUiXSwibGltaXRzIjpbeyJ0aWVyIjoiZGV2ZWxvcGVyL3NpbHZlciIsInR5cGUiOiJ0aHJvdHRsaW5nIn0seyJjaWRycyI6WyIxNjUuMTIzLjIzMS4zNyJdLCJ0eXBlIjoiY2xpZW50In1dfQ.EivNXeMQX9cNNk5RZ1FHyqWMOKPo8AYLxvvZ51Htgf6OXEcgG4fTsXnW_OJFNGAvJla_bVmgrOWKQ-OKrKZRPg";
    static final int    DELAY_MS       = 300;
    static final int    DEFAULT_TARGET = 10000;

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        int target = DEFAULT_TARGET;
        String outputFile = null;

        if (args.length >= 1) target     = Integer.parseInt(args[0]);
        if (args.length >= 2) outputFile = args[1];

        System.out.println("Starting scrape — target: " + target + " games");

        List<String[]> games = scrape(target);

        System.out.println("Scrape complete. Games collected: " + games.size());
        String path = saveCache(games, outputFile);
        System.out.println("Cache saved to: " + path);
    }

    // -----------------------------------------------------------------------
    // HTTP
    // -----------------------------------------------------------------------

    static String fetch(String url) {
        try {
            URLConnection conn = URI.create(url).toURL().openConnection();
            conn.setRequestProperty("Authorization", "Bearer " + TOKEN);
            conn.setRequestProperty("Accept", "application/json");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);

            InputStream stream = conn.getInputStream();
            Scanner scanner = new Scanner(stream, "UTF-8").useDelimiter("\\A");
            String result = scanner.hasNext() ? scanner.next() : "";
            System.out.println("  [HTTP 200] " + url);
            return result;
        } catch (Exception e) {
            System.out.println("  [HTTP ERR] " + url + " — " + e.getMessage());
            return null;
        }
    }

    // -----------------------------------------------------------------------
    // Scraper
    // -----------------------------------------------------------------------

    static List<String[]> scrape(int target) throws Exception {
        List<String[]> allGames = new ArrayList<>();

        // Step 1: fetch top Path of Legend player tags
        // These are the highest ELO ranked ladder players globally
        List<String> playerTags = fetchPathOfLegendTags(200);
        System.out.println("Fetched " + playerTags.size() + " top ranked player tags.");

        if (playerTags.isEmpty()) {
            System.out.println("No players found.");
            return allGames;
        }

        // Step 2: for each player, fetch their battlelog
        for (String tag : playerTags) {
            if (allGames.size() >= target) break;

            String encodedTag = tag.replace("#", "%23");
            String url = BASE + "/players/" + encodedTag + "/battlelog";
            String json = fetch(url);
            if (json == null) continue;

            List<String[]> battles = parseBattleLog(json);
            allGames.addAll(battles);
            System.out.println("  Player " + tag + " -> " + battles.size()
                    + " battles | total: " + allGames.size() + "/" + target);

            Thread.sleep(DELAY_MS);
        }

        return allGames.subList(0, Math.min(allGames.size(), target));
    }

    // -----------------------------------------------------------------------
    // Fetch top Path of Legend player tags
    // -----------------------------------------------------------------------

    /**
     * GET /locations/global/pathoflegend/players?limit=N
     *
     * Returns top ranked ladder (Path of Legend) players globally.
     * Response: {"items":[{"tag":"#ABC","name":"...","eloRating":3028,"rank":1,...},...]}
     *
     * Paginates using the "after" cursor if more players are needed.
     */
    static List<String> fetchPathOfLegendTags(int needed) throws Exception {
        List<String> tags = new ArrayList<>();
        String afterCursor = null;

        while (tags.size() < needed) {
            int pageSize = Math.min(needed - tags.size(), 200); // max 200 per page
            String url = BASE + "/locations/global/pathoflegend/players?limit=" + pageSize;
            if (afterCursor != null) url += "&after=" + afterCursor;

            String json = fetch(url);
            if (json == null) break;

            // Extract player tags from items array
            // Response: {"items":[{"tag":"#ABC",...},...],"paging":{"cursors":{"after":"xyz"}}}
            List<String> pageTags = extractPlayerTags(json);
            if (pageTags.isEmpty()) break;

            tags.addAll(pageTags);
            System.out.println("  Fetched page of " + pageTags.size()
                    + " players (total: " + tags.size() + ")");

            // Get next page cursor
            afterCursor = extractAfterCursor(json);
            if (afterCursor == null) break; // no more pages

            Thread.sleep(DELAY_MS);
        }

        return tags;
    }

    /**
     * Extract player tags from a Path of Legend ranking response.
     * Only extracts tags that start with "#" from inside "items":[...].
     */
    static List<String> extractPlayerTags(String json) {
        List<String> tags = new ArrayList<>();

        // Find the items array
        int itemsIdx = json.indexOf("\"items\":");
        if (itemsIdx == -1) return tags;

        int arrStart = json.indexOf("[", itemsIdx);
        int arrEnd   = findClosingBracket(json, arrStart);
        if (arrStart == -1 || arrEnd == -1) return tags;

        String itemsBlock = json.substring(arrStart, arrEnd);
        String marker = "\"tag\":\"";
        int search = 0;

        while (true) {
            int start = itemsBlock.indexOf(marker, search);
            if (start == -1) break;
            int valStart = start + marker.length();
            int valEnd   = itemsBlock.indexOf("\"", valStart);
            if (valEnd == -1) break;
            String tag = itemsBlock.substring(valStart, valEnd);
            if (tag.startsWith("#") && !tags.contains(tag)) {
                tags.add(tag);
            }
            search = valEnd + 1;
        }

        return tags;
    }

    /** Extract "after" cursor for pagination from paging.cursors.after */
    static String extractAfterCursor(String json) {
        String marker = "\"after\":\"";
        int start = json.indexOf(marker);
        if (start == -1) return null;
        int valStart = start + marker.length();
        int valEnd   = json.indexOf("\"", valStart);
        if (valEnd == -1) return null;
        String cursor = json.substring(valStart, valEnd);
        return cursor.isEmpty() ? null : cursor;
    }

    // -----------------------------------------------------------------------
    // Battle log parsing
    // -----------------------------------------------------------------------

    /**
     * Parse a player's battle log JSON into game records.
     *
     * The battlelog endpoint returns a flat JSON array:
     * [
     *   {
     *     "type": "PvP",
     *     "gameMode": {"name": "Ladder"},
     *     "team":     [{"tag":"#ABC", "trophyChange": 30,  "cards": [...]}],
     *     "opponent": [{"tag":"#XYZ", "trophyChange": -30, "cards": [...]}]
     *   },
     *   ...
     * ]
     *
     * Winner = team with positive trophyChange.
     * Only keeps standard 1v1 Ladder PvP battles.
     */
    static List<String[]> parseBattleLog(String json) {
        List<String[]> battles = new ArrayList<>();

        String[] rawBattles = json.split("(?=\\{\"type\":)");

        for (String battle : rawBattles) {
            if (battle.trim().isEmpty() || battle.trim().equals("[")) continue;

            // Only standard ladder PvP
            if (!battle.contains("\"type\":\"pathOfLegend\"")) continue;
            if (!battle.contains("\"name\":\"Ranked1v1_NewArena\"")) continue;

            // Locate team and opponent sections
            int teamIdx     = battle.indexOf("\"team\":");
            int opponentIdx = battle.indexOf("\"opponent\":");
            if (teamIdx == -1 || opponentIdx == -1) continue;

            String teamBlock     = battle.substring(teamIdx, opponentIdx);
            String opponentBlock = battle.substring(opponentIdx);

            List<String> teamCards     = extractCardNames(teamBlock);
            List<String> opponentCards = extractCardNames(opponentBlock);

            if (teamCards.size() < 8 || opponentCards.size() < 8) continue;

            // Determine winner from trophyChange
            int trophyChange = extractTrophyChange(teamBlock);
            if (trophyChange == 0) continue; // skip draws / unknown

            int winner = (trophyChange > 0) ? 0 : 1; // 0=team won, 1=opponent won

            String deck1Json = listToJson(teamCards.subList(0, 8));
            String deck2Json = listToJson(opponentCards.subList(0, 8));

            battles.add(new String[]{ deck1Json, deck2Json, String.valueOf(winner) });
        }

        return battles;
    }

    /** Extract trophyChange (possibly negative) from a JSON block. */
    static int extractTrophyChange(String block) {
        String marker = "\"trophyChange\":";
        int start = block.indexOf(marker);
        if (start == -1) return 0;
        int valStart = start + marker.length();
        int valEnd   = valStart;
        if (valEnd < block.length() && block.charAt(valEnd) == '-') valEnd++;
        while (valEnd < block.length() && Character.isDigit(block.charAt(valEnd))) valEnd++;
        try {
            return Integer.parseInt(block.substring(valStart, valEnd));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Extract card names from a team/opponent JSON block.
     * Looks for "name":"Card Name" inside the "cards":[...] array.
     */
    static List<String> extractCardNames(String block) {
        List<String> cards = new ArrayList<>();
        int cardsStart = block.indexOf("\"cards\":");
        if (cardsStart == -1) return cards;

        int arrStart = block.indexOf("[", cardsStart);
        int arrEnd   = findClosingBracket(block, arrStart);
        if (arrStart == -1 || arrEnd == -1) return cards;

        String cardsBlock = block.substring(arrStart, arrEnd);
        String marker = "\"name\":\"";
        int search = 0;
        while (true) {
            int start = cardsBlock.indexOf(marker, search);
            if (start == -1) break;
            int valStart = start + marker.length();
            int valEnd   = cardsBlock.indexOf("\"", valStart);
            if (valEnd == -1) break;
            cards.add(cardsBlock.substring(valStart, valEnd));
            search = valEnd + 1;
        }
        return cards;
    }

    /** Find the closing bracket matching the opening bracket at index start. */
    static int findClosingBracket(String s, int start) {
        if (start == -1 || start >= s.length()) return -1;
        char open  = s.charAt(start);
        char close = (open == '[') ? ']' : '}';
        int depth = 0;
        for (int i = start; i < s.length(); i++) {
            if (s.charAt(i) == open)  depth++;
            if (s.charAt(i) == close) depth--;
            if (depth == 0) return i;
        }
        return -1;
    }

    /** Convert a List<String> to a JSON array string: ["a","b","c"] */
    static String listToJson(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            sb.append("\"").append(items.get(i).replace("\"", "\\\"")).append("\"");
            if (i < items.size() - 1) sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }

    // -----------------------------------------------------------------------
    // Cache
    // -----------------------------------------------------------------------

    /**
     * Save games to a timestamped JSON cache file.
     *
     * {
     *   "meta": { "scraped_at": "...", "source": "...", "total_games": 1000 },
     *   "games": [
     *     {"deck1": [...], "deck2": [...], "winner": 0},
     *     ...
     *   ]
     * }
     */
    static String saveCache(List<String[]> games, String outputFile) throws IOException {
        if (outputFile == null) {
            outputFile = "royale_cache_" + System.currentTimeMillis() + ".json";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"meta\": {\n");
        sb.append("    \"scraped_at\": \"").append(java.time.LocalDateTime.now()).append("\",\n");
        sb.append("    \"source\": \"").append(BASE + "/locations/global/pathoflegend/players").append("\",\n");
        sb.append("    \"total_games\": ").append(games.size()).append("\n");
        sb.append("  },\n");
        sb.append("  \"games\": [\n");

        for (int i = 0; i < games.size(); i++) {
            String[] g = games.get(i);
            sb.append("    {\"deck1\": ").append(g[0])
                    .append(", \"deck2\": ").append(g[1])
                    .append(", \"winner\": ").append(g[2]).append("}");
            if (i < games.size() - 1) sb.append(",");
            sb.append("\n");
        }

        sb.append("  ]\n");
        sb.append("}\n");

        FileWriter fw = new FileWriter(outputFile);
        fw.write(sb.toString());
        fw.close();

        return outputFile;
    }
}