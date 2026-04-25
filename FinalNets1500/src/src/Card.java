import javax.swing.*;
import java.awt.*;

public class Card {

    private String name;
    private String imgPath;
    private Image image;

    public Card(String name) {

        this.name = name;
        this.imgPath = "images/" + name + ".png";
        this.image = new ImageIcon(this.imgPath).getImage();

    }

    public String getName() {
        return this.name;
    }

    public Image getImage() {
        return this.image;
    }
}