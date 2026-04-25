class UIController {
    private Card selectedCard;

    private DeckPanel deck1;
    private DeckPanel deck2;

    public void setSelectedCard(Card card) {
        this.selectedCard = card;
    }

    public void addToDeck1() {
        if (selectedCard != null) {
            deck1.addCard(selectedCard);
        }
    }

    public void addToDeck2() {
        if (selectedCard != null) {
            deck2.addCard(selectedCard);
        }
    }

    public void simulate() {
        // do yo thang backend do yo thang
    }
}