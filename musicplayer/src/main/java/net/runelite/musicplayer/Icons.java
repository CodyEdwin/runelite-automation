package net.runelite.musicplayer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.image.BufferedImage;
import javax.swing.ImageIcon;

/** Small icons drawn in code (glyph fonts aren't available everywhere, e.g. on Android). */
final class Icons
{
	private Icons()
	{
	}

	static ImageIcon icon(String kind, Color c)
	{
		return new ImageIcon(image(kind, 16, c));
	}

	static BufferedImage image(String kind, int s, Color c)
	{
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(c);
		g.scale(s / 16.0, s / 16.0);
		g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		switch (kind)
		{
			case "play":
				g.fill(new Polygon(new int[]{4, 13, 4}, new int[]{2, 8, 14}, 3));
				break;
			case "pause":
				g.fillRect(3, 2, 4, 12);
				g.fillRect(9, 2, 4, 12);
				break;
			case "next":
				g.fill(new Polygon(new int[]{2, 10, 2}, new int[]{2, 8, 14}, 3));
				g.fillRect(11, 2, 3, 12);
				break;
			case "prev":
				g.fill(new Polygon(new int[]{14, 6, 14}, new int[]{2, 8, 14}, 3));
				g.fillRect(2, 2, 3, 12);
				break;
			case "plus":
				g.drawLine(8, 3, 8, 13);
				g.drawLine(3, 8, 13, 8);
				break;
			case "x":
				g.drawLine(4, 4, 12, 12);
				g.drawLine(12, 4, 4, 12);
				break;
			case "down":
				g.drawLine(8, 2, 8, 10);
				g.drawLine(4, 7, 8, 11);
				g.drawLine(12, 7, 8, 11);
				g.drawLine(3, 14, 13, 14);
				break;
			case "up":
				g.drawLine(4, 10, 8, 5);
				g.drawLine(12, 10, 8, 5);
				break;
			case "dn":
				g.drawLine(4, 6, 8, 11);
				g.drawLine(12, 6, 8, 11);
				break;
			case "check":
				g.drawLine(3, 8, 7, 12);
				g.drawLine(7, 12, 13, 4);
				break;
			case "search":
				g.drawOval(2, 2, 9, 9);
				g.drawLine(10, 10, 14, 14);
				break;
			case "shuffle":
				g.drawLine(2, 4, 6, 4);
				g.drawLine(6, 4, 10, 12);
				g.drawLine(10, 12, 13, 12);
				g.drawLine(2, 12, 6, 12);
				g.drawLine(6, 12, 10, 4);
				g.drawLine(10, 4, 13, 4);
				g.drawLine(11, 2, 13, 4);
				g.drawLine(11, 6, 13, 4);
				g.drawLine(11, 10, 13, 12);
				g.drawLine(11, 14, 13, 12);
				break;
			case "repeat":
			case "repeat1":
				g.draw(new Arc2D.Double(2, 3, 12, 10, 20, 300, Arc2D.OPEN));
				g.fill(new Polygon(new int[]{11, 15, 15}, new int[]{4, 1, 7}, 3));
				if (kind.equals("repeat1"))
				{
					g.setStroke(new BasicStroke(1.5f));
					g.drawLine(8, 6, 8, 11);
				}
				break;
			case "note":
				g.fillOval(1, 10, 6, 5);
				g.fillOval(9, 8, 6, 5);
				g.fillRect(5, 2, 2, 11);
				g.fillRect(13, 1, 2, 10);
				g.fill(new Polygon(new int[]{5, 15, 15, 5}, new int[]{2, 0, 3, 5}, 4));
				break;
			default:
				break;
		}
		g.dispose();
		return img;
	}
}
