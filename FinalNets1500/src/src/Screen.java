import javax.swing.*;
import java.awt.*;
import java.util.List;

public class Screen extends JFrame {

    UIController controller;
    List<Card> cards;

    public Screen(List<Card> cards) {
        setLayout(new BorderLayout());

        add(createTopPanel(), BorderLayout.NORTH);
        add(createSelectionPanel(), BorderLayout.CENTER);

        this.cards = cards;

        this.controller = new UIController();
    }

    private JPanel createTopPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        panel.add(new DeckPanel("Deck 1"), BorderLayout.WEST);
        panel.add(new ButtonPanel(this.controller), BorderLayout.CENTER);
        panel.add(new DeckPanel("Deck 2"), BorderLayout.EAST);

        return panel;
    }

    private JScrollPane createSelectionPanel() {
        SelectionPanel selectionPanel = new SelectionPanel(this.cards, this.controller);

        return new JScrollPane(
                selectionPanel,
                JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        );
    }

    private List<Card> loadCards() {

        return null;

    }
}