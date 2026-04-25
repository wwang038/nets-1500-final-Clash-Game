import javax.swing.*;

public class ButtonPanel extends JPanel {

    public ButtonPanel(UIController controller) {
        JButton addToDeck1 = new JButton("Add to Deck 1");
        JButton addToDeck2 = new JButton("Add to Deck 2");
        JButton simulateBtn = new JButton("Simulate");

        addToDeck1.addActionListener(e -> controller.addToDeck1());
        addToDeck2.addActionListener(e -> controller.addToDeck2());
        simulateBtn.addActionListener(e -> controller.simulate());

        add(addToDeck1);
        add(addToDeck2);
        add(simulateBtn);
    }
}