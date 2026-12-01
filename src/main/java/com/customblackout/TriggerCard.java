package com.customblackout;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.api.Skill;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/** Editor for one trigger in the side panel. */
class TriggerCard extends JPanel
{
	private static final Color ACTIVE_START = new Color(60, 160, 60);
	private static final Color ACTIVE_STOP = new Color(200, 140, 40);

	private final Trigger trigger;
	private final CustomBlackoutPanel panel;
	private final JPanel body = new JPanel();
	private final JButton collapse = new JButton();
	private final JLabel status = new JLabel();
	private JLabel animLabel;

	TriggerCard(Trigger trigger, CustomBlackoutPanel panel)
	{
		this.trigger = trigger;
		this.panel = panel;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARKER_GRAY_COLOR);
		setBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, ColorScheme.DARKER_GRAY_COLOR));

		JPanel header = new JPanel(new BorderLayout(4, 0));
		header.setOpaque(false);
		header.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

		JCheckBox enabled = new JCheckBox();
		enabled.setOpaque(false);
		enabled.setSelected(trigger.enabled);
		enabled.setToolTipText("Enabled");
		enabled.addActionListener(e ->
		{
			trigger.enabled = enabled.isSelected();
			panel.changed();
		});

		JTextField name = new JTextField(trigger.name);
		onText(name, s -> trigger.name = s);

		JPanel buttons = new JPanel(new GridLayout(1, 0, 2, 0));
		buttons.setOpaque(false);
		collapse.setToolTipText("Show / hide settings");
		collapse.addActionListener(e ->
		{
			trigger.collapsed = !trigger.collapsed;
			refreshCollapse();
			panel.changed();
		});
		JButton up = smallButton("▲", "Move up", () -> panel.move(trigger, -1));
		JButton down = smallButton("▼", "Move down", () -> panel.move(trigger, 1));
		JButton duplicate = smallButton("⧉", "Duplicate this trigger (placed right below it)", () -> panel.duplicate(trigger));
		JButton delete = smallButton("✕", "Delete", () -> panel.delete(trigger));
		buttons.add(collapse);
		buttons.add(up);
		buttons.add(down);
		buttons.add(duplicate);
		buttons.add(delete);

		header.add(enabled, BorderLayout.WEST);
		header.add(name, BorderLayout.CENTER);

		// Buttons sit on the status row so the name keeps the full width
		status.setFont(FontManager.getRunescapeSmallFont());
		JPanel statusRow = new JPanel(new BorderLayout(4, 0));
		statusRow.setOpaque(false);
		statusRow.setBorder(BorderFactory.createEmptyBorder(0, 6, 4, 4));
		statusRow.add(status, BorderLayout.CENTER);
		statusRow.add(buttons, BorderLayout.EAST);

		JPanel top = new JPanel(new BorderLayout());
		top.setOpaque(false);
		top.add(header, BorderLayout.NORTH);
		top.add(statusRow, BorderLayout.SOUTH);

		body.setOpaque(false);
		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
		body.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));

		add(top, BorderLayout.NORTH);
		add(body, BorderLayout.CENTER);
		buildBody();
		refreshCollapse();
	}

	private void refreshCollapse()
	{
		collapse.setText(trigger.collapsed ? "+" : "−");
		body.setVisible(!trigger.collapsed);
		revalidate();
	}

	/** Called by the panel's refresh timer. */
	void updateStatus(boolean active, int currentAnim, int lastAnim)
	{
		if (animLabel != null)
		{
			if (trigger.animMatch == Trigger.AnimMatch.SAVED)
			{
				animLabel.setText("now " + savedLabel(currentAnim, "idle") + ", last " + savedLabel(lastAnim, "none"));
			}
			else
			{
				animLabel.setText("now " + activityName(currentAnim, "idle") + ", last " + activityName(lastAnim, "none"));
			}
		}
		Color c = !active ? ColorScheme.DARKER_GRAY_COLOR
			: trigger.effect == Trigger.Effect.START ? ACTIVE_START : ACTIVE_STOP;
		setBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, c));
		String what = trigger.type.getLabel() + " → " + trigger.effect;
		status.setText(active ? what + " (active)" : what);
		status.setForeground(active ? c.brighter() : Color.GRAY);
	}

	private void buildSavedActivities(Trigger t)
	{
		if (t.saved.isEmpty())
		{
			JLabel none = new JLabel("<html>Nothing saved yet. Start the activity, then press "
				+ "<b>Save current activity</b> (or <b>Save last activity</b> right after).</html>");
			none.setFont(FontManager.getRunescapeSmallFont());
			none.setForeground(Color.GRAY);
			fullRow(none);
		}
		for (Trigger.SavedActivity s : t.saved)
		{
			JTextField name = new JTextField(s.name);
			name.setToolTipText("Name of this saved activity");
			onText(name, v -> s.name = v);
			JButton remove = smallButton("✕", "Remove this saved activity", () ->
			{
				t.saved.remove(s);
				panel.changed();
				buildBody();
			});
			JPanel r = new JPanel(new BorderLayout(4, 0));
			r.setOpaque(false);
			r.add(name, BorderLayout.CENTER);
			r.add(remove, BorderLayout.EAST);
			fullRow(r);
		}

		JPanel buttons = new JPanel(new GridLayout(1, 2, 4, 0));
		buttons.setOpaque(false);
		JButton current = new JButton("Save current");
		current.setToolTipText("Save the activity your character is doing right now");
		current.addActionListener(e -> saveActivity(panel.currentAnimation(), "You aren't doing an activity right now."));
		JButton last = new JButton("Save last");
		last.setToolTipText("Save the last activity your character did");
		last.addActionListener(e -> saveActivity(panel.lastAnimation(), "You haven't done an activity yet this session."));
		buttons.add(current);
		buttons.add(last);
		fullRow(buttons);

		animLabel = new JLabel();
		animLabel.setFont(FontManager.getRunescapeSmallFont());
		row("Yours", animLabel);
	}

	private void saveActivity(int animation, String nothingMessage)
	{
		if (animation == -1)
		{
			JOptionPane.showMessageDialog(this, nothingMessage, "Custom Blackout", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		String existing = TriggerEngine.savedName(trigger, animation);
		if (existing != null)
		{
			JOptionPane.showMessageDialog(this, "That activity is already saved as '" + existing + "'.",
				"Custom Blackout", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		SkillingActivity known = SkillingActivity.of(animation);
		String suggested = known != null ? known.toString() : "Activity " + (trigger.saved.size() + 1);
		String name = (String) JOptionPane.showInputDialog(this, "Name for this activity:", "Custom Blackout",
			JOptionPane.PLAIN_MESSAGE, null, null, suggested);
		if (name == null)
		{
			return; // cancelled
		}
		trigger.saved.add(new Trigger.SavedActivity(name.trim().isEmpty() ? suggested : name.trim(), animation));
		panel.changed();
		buildBody();
	}

	private void addLastActivity()
	{
		SkillingActivity a = SkillingActivity.of(panel.lastAnimation());
		if (a == null || trigger.activities.contains(a))
		{
			return;
		}
		trigger.activities.add(a);
		panel.changed();
		buildBody();
	}

	private String savedLabel(int anim, String none)
	{
		if (anim == -1)
		{
			return none;
		}
		String name = TriggerEngine.savedName(trigger, anim);
		return name != null ? "'" + name + "'" : "not saved";
	}

	private static String activityName(int anim, String none)
	{
		if (anim == -1)
		{
			return none;
		}
		SkillingActivity a = SkillingActivity.of(anim);
		return a == null ? "other" : a.toString();
	}

	private void buildBody()
	{
		body.removeAll();
		animLabel = null;
		Trigger t = trigger;

		JComboBox<Trigger.Type> type = new JComboBox<>(Trigger.Type.values());
		type.setSelectedItem(t.type);
		type.setToolTipText(t.type.getTooltip());
		type.addActionListener(e ->
		{
			Trigger.Type picked = (Trigger.Type) type.getSelectedItem();
			if (picked == null || picked == t.type)
			{
				return;
			}
			t.type = picked;
			t.holdTicks = defaultHold(picked);
			t.latched = false;
			panel.changed();
			buildBody();
		});
		row("Trigger", type);

		JComboBox<Trigger.Effect> effect = new JComboBox<>(Trigger.Effect.values());
		effect.setSelectedItem(t.effect);
		effect.setToolTipText("Black out: turns the blackout on. Lift blackout: forces it off, overriding everything else.");
		effect.addActionListener(e ->
		{
			t.effect = (Trigger.Effect) effect.getSelectedItem();
			t.latched = false;
			panel.changed();
		});
		row("Effect", effect);

		List<TriggerGroup> groups = panel.groups();
		if (!groups.isEmpty())
		{
			List<GroupChoice> choices = new ArrayList<>();
			choices.add(new GroupChoice(null));
			GroupChoice current = choices.get(0);
			for (TriggerGroup g : groups)
			{
				GroupChoice c = new GroupChoice(g);
				choices.add(c);
				if (g.id.equals(t.groupId))
				{
					current = c;
				}
			}
			JComboBox<GroupChoice> group = new JComboBox<>(choices.toArray(new GroupChoice[0]));
			group.setSelectedItem(current);
			group.setToolTipText("Move this trigger to another group");
			group.addActionListener(e ->
			{
				GroupChoice c = (GroupChoice) group.getSelectedItem();
				if (c != null)
				{
					panel.setGroup(t, c.group);
				}
			});
			row("Group", group);
		}

		switch (t.type)
		{
			case GAME_MESSAGE:
				row("Chat", combo(Trigger.ChatFilter.values(), t.chatFilter, v -> t.chatFilter = v));
				textRows("Message", "Whole line must match; * is a wildcard, e.g. *you catch a shark*");
				break;
			case NOTIFICATION:
				textRows("Message", "Notification text; * is a wildcard");
				break;
			case OVERHEAD_TEXT:
				textRows("Text", "Overhead text; * is a wildcard");
				break;
			case XP_DROP:
				row("Skills", text("Comma separated, e.g. Mining, Smithing"));
				break;
			case SPAWNED:
				row("Kind", combo(Trigger.SpawnKind.values(), t.spawnKind, v -> t.spawnKind = v));
				row("When", combo(new String[]{"Spawns", "Despawns"}, t.despawn ? "Despawns" : "Spawns",
					v -> t.despawn = "Despawns".equals(v)));
				textRows("Names", "Comma separated names; * is a wildcard");
				break;
			case NPC_COMBAT:
				textRows("NPC names", "Comma separated names; * is a wildcard, e.g. *dragon");
				row("", check("Count NPCs attacking me", t.includeAttackers, v -> t.includeAttackers = v));
				break;
			case SKILLING:
				row("Skills", text("Comma separated, e.g. Woodcutting, Fishing"));
				break;
			case STAT:
				row("Skill", combo(Skill.values(), t.skill, v -> t.skill = v));
				row("Level", combo(Trigger.LevelType.values(), t.levelType, v -> t.levelType = v));
				row("Is", combo(Trigger.Compare.values(), t.compare, v -> t.compare = v));
				row("Value", spinner(t.value, -99, 200, v -> t.value = v, null));
				break;
			case INVENTORY:
				JComboBox<Trigger.InventoryMode> mode = combo(Trigger.InventoryMode.values(), t.inventoryMode, v ->
				{
					t.inventoryMode = v;
					buildBody();
				});
				row("Inventory is", mode);
				if (t.inventoryMode == Trigger.InventoryMode.ITEM_COUNT)
				{
					textRows("Item names", "Comma separated; * is a wildcard. Counts are summed.");
					row("Count is", combo(Trigger.Compare.values(), t.compare, v -> t.compare = v));
					row("Value", spinner(t.value, 0, Integer.MAX_VALUE, v -> t.value = v, null));
				}
				break;
			case LOCATION:
				row("X", spinner(t.x, 0, 20000, v -> t.x = v, null));
				row("Y", spinner(t.y, 0, 20000, v -> t.y = v, null));
				row("Plane", spinner(t.plane, 0, 3, v -> t.plane = v, null));
				row("Radius", spinner(t.radius, 0, 200, v -> t.radius = v, "Tiles from the point (square)"));
				JButton here = new JButton("Use my location");
				here.addActionListener(e -> panel.fillLocation(t, this::buildBody));
				row("", here);
				break;
			case ANIMATION:
				row("Match", combo(Trigger.AnimMatch.values(), t.animMatch, v ->
				{
					t.animMatch = v;
					buildBody();
				}));
				if (t.animMatch == Trigger.AnimMatch.SAVED)
				{
					buildSavedActivities(t);
				}
				else if (t.animMatch == Trigger.AnimMatch.ANYTHING)
				{
					row("Keep at it", spinner(t.sustainTicks, 1, 100, v -> t.sustainTicks = v,
						"Ticks you must keep animating before it counts, so eating or an emote doesn't set it off"));
					JTextField skills = new JTextField(t.skillFilter);
					skills.setToolTipText("Optional, comma separated skill names, e.g. Runecraft, Agility. "
						+ "If set, it only counts while you're getting XP in one of them.");
					onText(skills, s -> t.skillFilter = s);
					row("Only skills", skills);
					JLabel how = new JLabel("<html>Works for any activity: blacks out once you've kept animating "
						+ "for the ticks above, lifts when you stop.</html>");
					how.setFont(FontManager.getRunescapeSmallFont());
					how.setForeground(Color.GRAY);
					fullRow(how);
				}
				else
				{
					JPanel boxes = new JPanel(new GridLayout(0, 2, 2, 0));
					boxes.setOpaque(false);
					for (SkillingActivity a : SkillingActivity.values())
					{
						boxes.add(check(a.toString(), t.activities.contains(a), v ->
						{
							t.activities.remove(a);
							if (v)
							{
								t.activities.add(a);
							}
						}));
					}
					JLabel pick = new JLabel("Activities");
					pick.setFont(FontManager.getRunescapeSmallFont());
					fullRow(pick);
					fullRow(boxes);
					animLabel = new JLabel();
					animLabel.setFont(FontManager.getRunescapeSmallFont());
					JButton useLast = new JButton("Tick what I'm doing");
					useLast.setToolTipText("Ticks the activity your character last animated for");
					useLast.addActionListener(e -> addLastActivity());
					row("Yours", animLabel);
					row("", useLast);
				}
				break;
			case IDLE:
				row("Idle ticks", spinner(t.value, 1, 10000, v -> t.value = v, "Ticks without animating or moving"));
				break;
			default:
				break;
		}

		String holdTip = t.isEvent()
			? "How long the effect lasts after it fires. 0 = until a 'Lift blackout' event (for Black out)."
			: "Keep the effect this many ticks after the condition stops being true.";
		row(t.isEvent() ? "Lasts (ticks)" : "Linger (ticks)", spinner(t.holdTicks, 0, 100000, v -> t.holdTicks = v, holdTip));

		body.revalidate();
		body.repaint();
	}

	/** Combo box entry for the group picker (null group = ungrouped). */
	private static final class GroupChoice
	{
		private final TriggerGroup group;

		GroupChoice(TriggerGroup group)
		{
			this.group = group;
		}

		@Override
		public String toString()
		{
			return group == null ? "(ungrouped)" : group.name;
		}
	}

	private static final String CHOSEN = "Chosen activities";
	private static final String ANYTHING = "Keep doing anything";

	private static int defaultHold(Trigger.Type type)
	{
		switch (type)
		{
			case NPC_COMBAT:
				return 2;
			case SKILLING:
				return 5;
			default:
				return 0;
		}
	}

	// ---------------- small builders ----------------

	private void textRows(String label, String tip)
	{
		row(label, text(tip));
		row("", check("Regex (contains, case-insensitive)", trigger.regex, v ->
		{
			trigger.regex = v;
			buildBody();
		}));
	}

	private JTextField text(String tip)
	{
		JTextField f = new JTextField(trigger.text);
		f.setToolTipText(tip);
		onText(f, s ->
		{
			trigger.text = s;
			validateRegex(f);
		});
		validateRegex(f);
		return f;
	}

	private void validateRegex(JTextField f)
	{
		boolean bad = false;
		if (trigger.regex && !trigger.text.isEmpty())
		{
			try
			{
				Pattern.compile(trigger.text);
			}
			catch (PatternSyntaxException ex)
			{
				bad = true;
			}
		}
		f.setForeground(bad ? Color.RED : null);
	}

	private void onText(JTextField f, Consumer<String> setter)
	{
		f.getDocument().addDocumentListener(new DocumentListener()
		{
			private void update()
			{
				setter.accept(f.getText());
				panel.changed();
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
	}

	private <T> JComboBox<T> combo(T[] values, T selected, Consumer<T> setter)
	{
		JComboBox<T> box = new JComboBox<>(values);
		box.setSelectedItem(selected);
		box.addActionListener(e ->
		{
			@SuppressWarnings("unchecked")
			T v = (T) box.getSelectedItem();
			if (v != null)
			{
				setter.accept(v);
				panel.changed();
			}
		});
		return box;
	}

	private JCheckBox check(String label, boolean value, Consumer<Boolean> setter)
	{
		JCheckBox box = new JCheckBox(label, value);
		box.setOpaque(false);
		box.addActionListener(e ->
		{
			setter.accept(box.isSelected());
			panel.changed();
		});
		return box;
	}

	private JSpinner spinner(int value, int min, int max, IntConsumer setter, String tip)
	{
		JSpinner s = new JSpinner(new SpinnerNumberModel(Math.max(min, Math.min(max, value)), min, max, 1));
		s.setToolTipText(tip);
		s.addChangeListener(e ->
		{
			setter.accept((Integer) s.getValue());
			panel.changed();
		});
		return s;
	}

	private JButton smallButton(String text, String tip, Runnable action)
	{
		JButton b = new JButton(text);
		b.setToolTipText(tip);
		b.setMargin(new java.awt.Insets(0, 3, 0, 3));
		b.setFocusable(false);
		b.addActionListener(e -> action.run());
		return b;
	}

	private void fullRow(JComponent c)
	{
		JPanel r = new JPanel(new BorderLayout());
		r.setOpaque(false);
		r.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
		r.add(c, BorderLayout.CENTER);
		r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
		body.add(r);
	}

	private void row(String label, JComponent field)
	{
		JPanel r = new JPanel(new BorderLayout(4, 0));
		r.setOpaque(false);
		r.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
		JLabel l = new JLabel(label);
		l.setPreferredSize(new Dimension(78, 20));
		l.setFont(FontManager.getRunescapeSmallFont());
		r.add(l, BorderLayout.WEST);
		r.add(field, BorderLayout.CENTER);
		r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
		body.add(r);
		body.add(Box.createVerticalStrut(1));
	}
}
