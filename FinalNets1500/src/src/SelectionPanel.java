import javax.swing.*;
import java.awt.*;
import java.util.List;

public class SelectionPanel extends JPanel {

    private UIController controller;
    private JButton selectedButton = null;

    public SelectionPanel(List<Card> cards, UIController controller) {
        this.controller = controller;

        setLayout(new GridLayout(0, 4, 10, 10)); // rows auto, 4 columns, spacing

        for (Card card : cards) {
            JButton btn = new JButton((Icon) card.getImage());
            btn.setFocusPainted(false);

            btn.addActionListener(e -> selectCard(card, btn));

            add(btn);
        }
    }

    private void selectCard(Card card, JButton btn) {
        // remove highlight from previous
        if (selectedButton != null) {
            selectedButton.setBorder(UIManager.getBorder("Button.border"));
        }

        // highlight new selection
        selectedButton = btn;
        btn.setBorder(BorderFactory.createLineBorder(Color.YELLOW, 3));

        // tell controller
        controller.setSelectedCard(card);
    }


}
