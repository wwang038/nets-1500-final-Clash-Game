import java.util.ArrayList;
import java.util.List;

class Deck {
    private List<Card> cards;
    private final int MAX_SIZE = 8;

    public Deck() {
        cards = new ArrayList<>();
    }

    public boolean addCard(Card card) {
        if (cards.size() >= MAX_SIZE || cards.contains(card)) return false;
        return cards.add(card);
    }

    public void removeCard(Card card) {
        cards.remove(card);
    }

    public List<Card> getCards() {
        return cards;
    }
}