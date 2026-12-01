package com.customblackout;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** Side panel listing the custom triggers in switchable groups, Watchdog-style. */
class CustomBlackoutPanel extends PluginPanel
{
	private static final String TITLE = "Custom Blackout";

	private final CustomBlackoutPlugin plugin;
	private final TriggerEngine engine;
	private final Client client;
	private final ClientThread clientThread;

	private final JLabel status = new JLabel();
	private final JPanel list = new JPanel();
	private final Map<Trigger, TriggerCard> cards = new IdentityHashMap<>();
	private final Map<TriggerGroup, JLabel> groupStatus = new IdentityHashMap<>();
	private final Timer refresh;

	CustomBlackoutPanel(CustomBlackoutPlugin plugin, TriggerEngine engine, Client client, ClientThread clientThread)
	{
		this.plugin = plugin;
		this.engine = engine;
		this.client = client;
		this.clientThread = clientThread;

		setLayout(new BorderLayout(0, 6));
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

		JPanel top = new JPanel(new BorderLayout(0, 6));
		JLabel title = new JLabel("Custom Blackout triggers");
		title.setFont(FontManager.getRunescapeBoldFont());
		status.setFont(FontManager.getRunescapeSmallFont());

		JPanel buttons = new JPanel(new GridLayout(2, 2, 4, 4));
		buttons.add(button("Add trigger", "Add a new ungrouped trigger", () -> addTrigger(null)));
		buttons.add(button("Add group", "Add a group: a set of triggers switched on and off together", this::addGroup));
		buttons.add(button("Import", "Add triggers and groups from the clipboard", this::importTriggers));
		buttons.add(button("Export", "Copy all triggers and groups to the clipboard",
			() -> exportTriggers(engine.getGroups(), engine.getTriggers())));

		JLabel help = new JLabel("<html>Each trigger either blacks out the screen or lifts it. "
			+ "<b>Lift</b> always wins. Events (chat, XP drop, sound...) last for the set ticks, "
			+ "or with 0 until a Lift event. Conditions (combat, location...) apply while true. "
			+ "Put the triggers for one activity in a <b>group</b> to switch them all on or off at once.</html>");
		help.setFont(FontManager.getRunescapeSmallFont());
		help.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		JPanel header = new JPanel();
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
		title.setAlignmentX(LEFT_ALIGNMENT);
		status.setAlignmentX(LEFT_ALIGNMENT);
		help.setAlignmentX(LEFT_ALIGNMENT);
		header.add(title);
		header.add(Box.createVerticalStrut(2));
		header.add(status);
		header.add(Box.createVerticalStrut(4));
		header.add(help);

		top.add(header, BorderLayout.NORTH);
		top.add(buttons, BorderLayout.SOUTH);

		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));

		add(top, BorderLayout.NORTH);
		add(list, BorderLayout.CENTER);

		rebuild();
		refresh = new Timer(300, e -> updateStatus());
	}

	@Override
	public void onActivate()
	{
		updateStatus();
		refresh.start();
	}

	@Override
	public void onDeactivate()
	{
		refresh.stop();
	}

	void shutDown()
	{
		refresh.stop();
	}

	// ---------------- layout ----------------

	void rebuild()
	{
		list.removeAll();
		cards.clear();
		groupStatus.clear();

		for (TriggerGroup g : engine.getGroups())
		{
			addRow(groupHeader(g));
			if (!g.collapsed)
			{
				List<Trigger> members = triggersIn(g.id);
				for (Trigger t : members)
				{
					addCard(t, true);
				}
				if (members.isEmpty())
				{
					addRow(note("  Empty group - press + to add a trigger."));
				}
			}
			list.add(Box.createVerticalStrut(6));
		}

		List<Trigger> loose = triggersIn(null);
		if (!loose.isEmpty() && !engine.getGroups().isEmpty())
		{
			JLabel l = new JLabel("Ungrouped");
			l.setFont(FontManager.getRunescapeBoldFont());
			l.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
			addRow(l);
		}
		for (Trigger t : loose)
		{
			addCard(t, false);
		}
		if (engine.getTriggers().isEmpty() && engine.getGroups().isEmpty())
		{
			addRow(note("No triggers yet - press Add trigger or Add group."));
		}

		updateStatus();
		list.revalidate();
		list.repaint();
	}

	private void addCard(Trigger t, boolean indented)
	{
		TriggerCard card = new TriggerCard(t, this);
		cards.put(t, card);
		if (indented)
		{
			JPanel wrap = new JPanel(new BorderLayout());
			wrap.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
			wrap.add(card, BorderLayout.CENTER);
			addRow(wrap);
		}
		else
		{
			addRow(card);
		}
		list.add(Box.createVerticalStrut(4));
	}

	private void addRow(JComponent c)
	{
		c.setAlignmentX(LEFT_ALIGNMENT);
		list.add(c);
	}

	private JLabel note(String text)
	{
		JLabel l = new JLabel(text);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return l;
	}

	private JPanel groupHeader(TriggerGroup g)
	{
		JPanel p = new JPanel(new BorderLayout(4, 0));
		p.setBackground(ColorScheme.DARK_GRAY_COLOR);
		p.setBorder(BorderFactory.createEmptyBorder(4, 4, 2, 4));

		JCheckBox on = new JCheckBox();
		on.setOpaque(false);
		on.setSelected(g.enabled);
		on.setToolTipText("Switch every trigger in this group on or off");
		on.addActionListener(e ->
		{
			g.enabled = on.isSelected();
			if (!g.enabled)
			{
				engine.clearGroupState(g);
			}
			changed();
		});

		JTextField name = new JTextField(g.name);
		name.setFont(FontManager.getRunescapeBoldFont());
		name.getDocument().addDocumentListener(new DocumentListener()
		{
			private void update()
			{
				g.name = name.getText();
				changed();
			}

			@Override
			public void insertUpdate(DocumentEvent e)
			{
				update();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				update();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				update();
			}
		});

		JPanel buttons = new JPanel(new GridLayout(1, 0, 2, 0));
		buttons.setOpaque(false);
		buttons.add(small("+", "Add a trigger to this group", () -> addTrigger(g)));
		buttons.add(small(g.collapsed ? "▸" : "▾", "Show / hide this group's triggers", () ->
		{
			g.collapsed = !g.collapsed;
			changed();
			rebuild();
		}));
		buttons.add(small("▲", "Move group up", () -> moveGroup(g, -1)));
		buttons.add(small("▼", "Move group down", () -> moveGroup(g, 1)));
		buttons.add(small("⎘", "Copy just this group to the clipboard",
			() -> exportTriggers(Collections.singletonList(g), triggersIn(g.id))));
		buttons.add(small("✕", "Delete group", () -> deleteGroup(g)));

		JLabel info = new JLabel();
		info.setFont(FontManager.getRunescapeSmallFont());
		info.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
		groupStatus.put(g, info);

		// Name gets the full width on its own row; buttons + status share the row below
		JPanel nameRow = new JPanel(new BorderLayout(4, 0));
		nameRow.setOpaque(false);
		nameRow.add(on, BorderLayout.WEST);
		nameRow.add(name, BorderLayout.CENTER);

		JPanel buttonRow = new JPanel(new BorderLayout(4, 0));
		buttonRow.setOpaque(false);
		buttonRow.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
		buttonRow.add(info, BorderLayout.CENTER);
		buttonRow.add(buttons, BorderLayout.EAST);

		p.add(nameRow, BorderLayout.NORTH);
		p.add(buttonRow, BorderLayout.SOUTH);
		return p;
	}

	private void updateStatus()
	{
		boolean on = plugin.isBlackoutActive();
		String text = plugin.isPaused() ? "Blackout: paused (hotkey)" : on ? "Blackout: ON" : "Blackout: off";
		status.setText(text);
		status.setForeground(on ? ColorScheme.PROGRESS_COMPLETE_COLOR : ColorScheme.LIGHT_GRAY_COLOR);

		for (Map.Entry<Trigger, TriggerCard> e : cards.entrySet())
		{
			e.getValue().updateStatus(engine.isActive(e.getKey()), engine.getCurrentAnimation(), engine.getLastAnimation());
		}
		for (Map.Entry<TriggerGroup, JLabel> e : groupStatus.entrySet())
		{
			TriggerGroup g = e.getKey();
			List<Trigger> members = triggersIn(g.id);
			long active = members.stream().filter(engine::isActive).count();
			String s = members.size() + (members.size() == 1 ? " trigger" : " triggers");
			if (!g.enabled)
			{
				s += " - off";
			}
			else if (active > 0)
			{
				s += " - " + active + " active";
			}
			e.getValue().setText(s);
			e.getValue().setForeground(!g.enabled ? Color.GRAY
				: active > 0 ? ColorScheme.PROGRESS_COMPLETE_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
		}
	}

	// ---------------- helpers for cards ----------------

	List<TriggerGroup> groups()
	{
		return engine.getGroups();
	}

	private List<Trigger> triggersIn(String groupId)
	{
		List<Trigger> out = new ArrayList<>();
		for (Trigger t : engine.getTriggers())
		{
			if (Objects.equals(t.groupId, groupId))
			{
				out.add(t);
			}
		}
		return out;
	}

	int currentAnimation()
	{
		return engine.getCurrentAnimation();
	}

	int lastAnimation()
	{
		return engine.getLastAnimation();
	}

	void changed()
	{
		engine.save();
	}

	/** Rebuild after the current Swing event finishes (the source component is about to be removed). */
	void rebuildLater()
	{
		SwingUtilities.invokeLater(this::rebuild);
	}

	// ---------------- trigger actions ----------------

	private void addTrigger(TriggerGroup g)
	{
		Trigger t = new Trigger();
		if (g != null)
		{
			t.groupId = g.id;
			g.collapsed = false;
		}
		engine.getTriggers().add(t);
		changed();
		rebuild();
	}

	void duplicate(Trigger t)
	{
		Trigger copy = engine.copy(t);
		List<Trigger> all = engine.getTriggers();
		int i = all.indexOf(t);
		if (i < 0)
		{
			return;
		}
		all.add(i + 1, copy);
		changed();
		rebuild();
	}

	void delete(Trigger t)
	{
		int ok = JOptionPane.showConfirmDialog(this, "Delete trigger '" + t.name + "'?", TITLE,
			JOptionPane.YES_NO_OPTION);
		if (ok == JOptionPane.YES_OPTION)
		{
			engine.getTriggers().remove(t);
			changed();
			rebuild();
		}
	}

	/** Moves a trigger past its neighbour in the same group. */
	void move(Trigger t, int dir)
	{
		List<Trigger> all = new ArrayList<>(engine.getTriggers());
		int i = all.indexOf(t);
		if (i < 0)
		{
			return;
		}
		int j = i + dir;
		while (j >= 0 && j < all.size() && !Objects.equals(all.get(j).groupId, t.groupId))
		{
			j += dir;
		}
		if (j < 0 || j >= all.size())
		{
			return;
		}
		Collections.swap(all, i, j);
		engine.getTriggers().clear();
		engine.getTriggers().addAll(all);
		changed();
		rebuild();
	}

	void setGroup(Trigger t, TriggerGroup g)
	{
		String id = g == null ? null : g.id;
		if (Objects.equals(id, t.groupId))
		{
			return;
		}
		t.groupId = id;
		t.latched = false;
		changed();
		rebuildLater();
	}

	void fillLocation(Trigger t, Runnable after)
	{
		clientThread.invoke(() ->
		{
			Player me = client.getLocalPlayer();
			if (me == null)
			{
				return;
			}
			WorldPoint wp = WorldPoint.fromLocalInstance(client, me.getLocalLocation());
			SwingUtilities.invokeLater(() ->
			{
				t.x = wp.getX();
				t.y = wp.getY();
				t.plane = wp.getPlane();
				changed();
				after.run();
			});
		});
	}

	// ---------------- group actions ----------------

	private void addGroup()
	{
		TriggerGroup g = new TriggerGroup();
		g.name = "Group " + (engine.getGroups().size() + 1);
		engine.getGroups().add(g);
		changed();
		rebuild();
	}

	private void moveGroup(TriggerGroup g, int dir)
	{
		List<TriggerGroup> all = new ArrayList<>(engine.getGroups());
		int i = all.indexOf(g);
		int j = i + dir;
		if (i < 0 || j < 0 || j >= all.size())
		{
			return;
		}
		Collections.swap(all, i, j);
		engine.getGroups().clear();
		engine.getGroups().addAll(all);
		changed();
		rebuild();
	}

	private void deleteGroup(TriggerGroup g)
	{
		List<Trigger> members = triggersIn(g.id);
		int choice;
		if (members.isEmpty())
		{
			choice = JOptionPane.showConfirmDialog(this, "Delete group '" + g.name + "'?", TITLE,
				JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION ? 0 : 2;
		}
		else
		{
			Object[] options = {"Delete its triggers", "Keep them ungrouped", "Cancel"};
			choice = JOptionPane.showOptionDialog(this,
				"Delete group '" + g.name + "'? It has " + members.size() + " trigger(s).", TITLE,
				JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[2]);
		}
		if (choice == 0)
		{
			engine.getTriggers().removeAll(members);
		}
		else if (choice == 1)
		{
			for (Trigger t : members)
			{
				t.groupId = null;
			}
		}
		else
		{
			return;
		}
		engine.getGroups().remove(g);
		changed();
		rebuild();
	}

	// ---------------- import / export ----------------

	private void exportTriggers(List<TriggerGroup> groups, List<Trigger> triggers)
	{
		String json = engine.exportJson(groups, triggers);
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(json), null);
		JOptionPane.showMessageDialog(this, groups.size() + " group(s) and " + triggers.size()
			+ " trigger(s) copied to the clipboard.", TITLE, JOptionPane.INFORMATION_MESSAGE);
	}

	private void importTriggers()
	{
		TriggerEngine.Imported imported;
		try
		{
			String json = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
			imported = engine.parseImport(json.trim());
		}
		catch (Exception ex)
		{
			imported = null;
		}
		if (imported == null || (imported.triggers.isEmpty() && imported.groups.isEmpty()))
		{
			JOptionPane.showMessageDialog(this, "The clipboard doesn't hold exported Custom Blackout triggers.",
				TITLE, JOptionPane.WARNING_MESSAGE);
			return;
		}
		engine.getGroups().addAll(imported.groups);
		engine.getTriggers().addAll(imported.triggers);
		changed();
		rebuild();
		JOptionPane.showMessageDialog(this, "Imported " + imported.groups.size() + " group(s) and "
			+ imported.triggers.size() + " trigger(s).", TITLE, JOptionPane.INFORMATION_MESSAGE);
	}

	// ---------------- small widgets ----------------

	private static JButton button(String text, String tip, Runnable action)
	{
		JButton b = new JButton(text);
		b.setToolTipText(tip);
		b.addActionListener(e -> action.run());
		return b;
	}

	private static JButton small(String text, String tip, Runnable action)
	{
		JButton b = button(text, tip, action);
		b.setMargin(new java.awt.Insets(0, 3, 0, 3));
		b.setFocusable(false);
		return b;
	}
}
