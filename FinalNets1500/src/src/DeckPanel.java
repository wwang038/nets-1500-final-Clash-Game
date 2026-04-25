import javax.swing.*;
import java.awt.*;

public class DeckPanel extends JPanel {

    private Deck deck;
    private String name;

    public DeckPanel(String name) {
        this.name = name;
        setBorder(BorderFactory.createTitledBorder(name));
        setLayout(new FlowLayout());

        deck = new Deck();
    }

    public void addCard(Card card) {
        if (deck.addCard(card)) {
            add(new JLabel((Icon) card.getImage()));
            revalidate();
            repaint();
        }
    }

}
