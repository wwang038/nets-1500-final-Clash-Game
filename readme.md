# Clash Royale Deck Evaluator

## The Game

Clash Royale is a real-time card game where two players each deploy an 8-card deck to attack and defend towers. Our project turns this into an analytical challenge: given an opponent's full deck and 4 pre-selected cards of your own, you must pick 4 more cards to complete your deck. Once you finish, our evaluator scores your deck and predicts your likelihood of winning.

The core question the evaluator answers is: **given what your opponent is playing, how good is your deck?**

---

## Two Approaches to Measuring "How Good"

When thinking about what makes a deck strong, two ideas come up naturally.

The first is **internal quality** — how well do your 8 cards work together? Cards that frequently appear alongside each other in top-level play have proven synergy. A deck where every card complements every other card is inherently strong regardless of the opponent.

The second is **matchup quality** — how well do your specific cards beat your opponent's specific cards? A deck can be internally coherent but still lose badly if the opponent plays cards that neutralize your strategy.

So we built both, measured both, and let the data tell us which one matters more.

---

## The Data

We scraped ~4,500 battles from the **Path of Legend** ladder — the highest rank tier in Clash Royale, where only the top players compete. Each battle record contains `deck1`, `deck2` (8 cards each), and `winner` (0 or 1). Because these are all top-ranked players, we can safely assume every deck encountered is a viable, well-constructed deck. This lets us measure synergy purely through co-occurrence without worrying about bad decks polluting the signal.

---

## Approach 1: Synergy Score (How Good Is Our Deck?)

We model card relationships as a **weighted undirected graph** where nodes are cards and edge weight(A, B) is the number of times cards A and B appear together in the same deck across all 4,500 games. Cards that always appear together have high edge weight; cards that never appear together have zero.

To score a pair of cards, we use **neighborhood overlap** — a concept directly from the Social Networks module of the course. Neighborhood overlap between two nodes A and B is defined as the fraction of their shared neighbors out of all their neighbors combined. In our context, the "neighbors" of a card are all the cards it has co-occurred with, so:

```
overlap(A, B) = co_occur(A, B) / (appear(A) + appear(B) - co_occur(A, B))
```

This is the Jaccard similarity between the two cards' co-occurrence profiles. A score of 1 means the two cards always appear together; a score of 0 means they never do.

The **synergy score** for a full 8-card deck is the average neighborhood overlap across all 8C2 = 28 card pairs:

```
synergy_score = Σ overlap(A, B) / 28
```

Across our dataset, synergy scores ranged from 0.023 to 0.260 with a median of 0.143.

---

## Approach 2: Counter Score (How Well Does Our Deck Beat Theirs?)

For the counter score, we build a **directed win-rate graph** where the edge weight from card A to card B represents how often decks containing card A beat decks containing card B across all recorded battles.

But not all opponent cards are equally important to counter. A card that appears as a key connector across many different top-ladder deck archetypes is much harder to specifically counter — it bridges many different strategies. Beating it is worth more than beating a niche card that only appears in one style of deck.

To capture this, we compute **betweenness centrality** on the card co-occurrence graph. Betweenness centrality — a core concept from the Graph Algorithms module — measures how often a node lies on the shortest path between two other nodes. In our graph, a high-betweenness card is one that bridges many clusters of co-occurring cards, making it a meta-connector. We use this as a difficulty multiplier in the counter score:

```
counter_score = Σ win_rate(your_card → opp_card) × betweenness(opp_card)
                ÷ Σ betweenness(opp_card)
```

Summed across all 64 card pairs (8 yours × 8 theirs), then normalized to [0, 1]. A score of 0.5 is neutral; above 0.5 means a favorable matchup.

Betweenness is computed using **Brandes' algorithm**, which internally runs a full BFS from every node in the graph. This is the most computationally significant algorithm in the project — O(VE) — but with only 120 unique cards it runs in well under a second.

Across our dataset, counter scores ranged from 0.306 to 0.686 with a median of 0.494.

---

## Finding the Right Balance: Hyperparameter Tuning

The two scores operate on different natural scales — synergy scores cluster around 0.14 while counter scores cluster around 0.49. Before combining them, we searched for the best relative weighting using **linear search** over a synergy coefficient α:

```
total_score(deck) = α × synergy_score + counter_score
```

For each value of α from 0.0 to 10.0 in steps of 0.05, we computed total scores for both decks in every game, predicted the winner as whichever deck scored higher, and measured accuracy against the actual outcome.

The result was illuminating: **counter score alone (α = 0) already outperforms synergy alone, and the best accuracy is achieved at a low α**, meaning matchup-specific counter relationships are far more predictive of individual game outcomes than internal deck synergy. This makes intuitive sense — at the top of the ladder, every deck already has strong synergy by definition. What separates winners from losers in any given game is how well their specific cards match up against each other.

The tuned α is used in the final evaluator to give appropriate weight to both components.

---

## Graph and Graph Algorithm Concepts (from Class)

**BFS — Card Recommendation**
When the player has 4 pre-selected cards and needs to pick 4 more, we run a **multi-source BFS** starting simultaneously from all 4 selected cards on the co-occurrence graph. Cards reached in BFS layer 1 are direct frequent partners (full weight); layer 2 are indirect synergies (half weight). The top-scoring unvisited cards are returned as suggestions. This directly applies BFS as a discovery algorithm — the layered structure of BFS naturally ranks cards by how close they are to the player's existing selections in the meta graph.

**DFS — Archetype Detection**
We run **DFS** on the co-occurrence graph with a minimum edge weight threshold, only traversing edges where two cards have appeared together at least T times. Each connected component found by DFS is a distinct deck archetype — a cluster of cards that form a coherent playstyle (e.g. Hog Cycle, X-Bow, LavaLoon). Once the player finalizes their deck, we label it by finding the archetype with the most card overlap. This applies DFS for connected component detection — a direct application from the Graph Algorithms module.

**Brandes' Algorithm (BFS-based Betweenness Centrality)**
Used in the counter score to compute the importance of each opponent card. Internally runs BFS from every node, then back-propagates dependency scores to accumulate betweenness. Normalized by (n−1)(n−2) so all values fall in [0, 1].

---

## Social Network Concepts (from Class)

**Neighborhood Overlap**
The synergy score formula is exactly the neighborhood overlap / Jaccard similarity formula covered in the Social Networks lectures. Applied here not to people and friendships, but to cards and co-occurrences — the mathematical structure is identical.

**Weighted Co-occurrence Graph**
The card graph is a social-network-style affiliation structure: cards are nodes, and their connections reflect shared "membership" in the same decks, analogous to people connected through shared groups or interests.

**Betweenness as a Centrality Measure**
Betweenness centrality is a key measure of node importance in social networks. Here it identifies which cards are the most meta-central — the ones that bridge many different playstyles — and uses that centrality to weight how valuable it is to counter them.

---

## Summary

| Component | Formula | Concept |
|---|---|---|
| Synergy score | Avg neighborhood overlap across 28 pairs | Neighborhood Overlap (Social Networks) |
| Counter score | Σ win_rate × betweenness, normalized | Betweenness Centrality (Graph Algorithms) |
| Card recommendation | Multi-source BFS on co-occurrence graph | BFS (Graph Algorithms) |
| Archetype detection | DFS connected components with threshold | DFS (Graph Algorithms) |
| Hyperparameter tuning | Linear search over synergy coefficient α | — |
| Final score | α × synergy + counter | Weighted combination |