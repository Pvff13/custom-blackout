package com.customblackout;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.OverheadTextChanged;
import net.runelite.api.events.PlayerDespawned;
import net.runelite.api.events.PlayerSpawned;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.NotificationFired;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.Text;

/**
 * Runs the user's custom triggers. Events fire from the event bus; conditions are re-checked
 * every game tick (both on the client thread). The overlay asks {@link #isBlackout()} /
 * {@link #isSuppressed()} every frame.
 */
@Slf4j
@Singleton
class TriggerEngine
{
	static final String TRIGGERS_KEY = "triggers";
	static final String GROUPS_KEY = "groups";
	private static final int INVENTORY_ID = 93;

	@Inject
	private Client client;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private Gson gson;

	@Getter
	private final List<Trigger> triggers = new CopyOnWriteArrayList<>();
	@Getter
	private final List<TriggerGroup> groups = new CopyOnWriteArrayList<>();

	@Getter
	private volatile int tick;
	@Getter
	private volatile Actor combatTarget;

	private final Map<Skill, Integer> lastXp = new EnumMap<>(Skill.class);
	private final Map<Skill, Integer> lastXpTick = new EnumMap<>(Skill.class);
	private int lastBusyTick;
	/** Tick the current run of animating started, and how many idle ticks in a row we've seen. */
	private int streakStart;
	private int idleRun = 2;

	/** For the editor: current animation and the last non-idle one seen. */
	@Getter
	private volatile int currentAnimation = -1;
	@Getter
	private volatile int lastAnimation = -1;

	// ---------------- persistence ----------------

	void load()
	{
		groups.clear();
		String groupJson = configManager.getConfiguration(CustomBlackoutConfig.GROUP, GROUPS_KEY);
		if (groupJson != null && !groupJson.isEmpty())
		{
			try
			{
				groups.addAll(parseGroups(gson.fromJson(groupJson, JsonArray.class)));
			}
			catch (JsonParseException | IllegalStateException | ClassCastException ex)
			{
				log.warn("Could not read Custom Blackout groups", ex);
			}
		}
		triggers.clear();
		String json = configManager.getConfiguration(CustomBlackoutConfig.GROUP, TRIGGERS_KEY);
		triggers.addAll(parse(json));
		for (Trigger t : triggers)
		{
			if (t.groupId != null && group(t.groupId) == null)
			{
				t.groupId = null; // group was lost; keep the trigger as ungrouped
			}
		}
	}

	void save()
	{
		configManager.setConfiguration(CustomBlackoutConfig.GROUP, GROUPS_KEY, gson.toJson(groups));
		configManager.setConfiguration(CustomBlackoutConfig.GROUP, TRIGGERS_KEY, gson.toJson(triggers));
	}

	/** Deep copy with fresh runtime state; same group. */
	Trigger copy(Trigger t)
	{
		Trigger c = parseStrict(gson.toJson(Collections.singletonList(t))).get(0);
		c.name = nextName(t.name);
		c.collapsed = false;
		return c;
	}

	/** "Obstacle 3" -> "Obstacle 4"; anything else gets " 2" added. */
	static String nextName(String name)
	{
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)([0-9]+)$").matcher(name);
		if (m.matches())
		{
			try
			{
				return m.group(1) + (Long.parseLong(m.group(2)) + 1);
			}
			catch (NumberFormatException ignored)
			{
				// absurdly long number; fall through
			}
		}
		return name + " 2";
	}

	TriggerGroup group(String id)
	{
		if (id == null)
		{
			return null;
		}
		for (TriggerGroup g : groups)
		{
			if (id.equals(g.id))
			{
				return g;
			}
		}
		return null;
	}

	/** Trigger switched on and, if it is in a group, that group switched on too. */
	boolean isEnabled(Trigger t)
	{
		if (!t.enabled)
		{
			return false;
		}
		TriggerGroup g = group(t.groupId);
		return g == null || g.enabled;
	}

	/** Called when a group is switched off so its "until stopped" blackouts don't come back later. */
	void clearGroupState(TriggerGroup g)
	{
		for (Trigger t : triggers)
		{
			if (g.id.equals(t.groupId))
			{
				t.latched = false;
				t.lastActiveTick = Integer.MIN_VALUE / 2;
			}
		}
	}

	/** Export: groups + triggers in one object. */
	String exportJson(List<TriggerGroup> exportGroups, List<Trigger> exportTriggers)
	{
		JsonObject o = new JsonObject();
		o.add("groups", gson.toJsonTree(exportGroups));
		o.add("triggers", gson.toJsonTree(exportTriggers));
		return gson.toJson(o);
	}

	/** Import result: new groups (fresh ids) and their triggers re-pointed at them. */
	static class Imported
	{
		final List<TriggerGroup> groups = new ArrayList<>();
		final List<Trigger> triggers = new ArrayList<>();
	}

	/**
	 * Accepts the current export format and the older plain trigger list.
	 * @throws JsonParseException on bad input
	 */
	Imported parseImport(String json)
	{
		JsonElement root = gson.fromJson(json, JsonElement.class);
		Imported out = new Imported();
		JsonArray triggerArray;
		Map<String, String> idMap = new HashMap<>();
		if (root != null && root.isJsonObject())
		{
			JsonObject o = root.getAsJsonObject();
			if (o.has("groups") && o.get("groups").isJsonArray())
			{
				for (TriggerGroup g : parseGroups(o.getAsJsonArray("groups")))
				{
					String fresh = UUID.randomUUID().toString();
					idMap.put(g.id, fresh);
					g.id = fresh;
					out.groups.add(g);
				}
			}
			if (!o.has("triggers") || !o.get("triggers").isJsonArray())
			{
				throw new JsonParseException("no triggers");
			}
			triggerArray = o.getAsJsonArray("triggers");
		}
		else if (root != null && root.isJsonArray())
		{
			triggerArray = root.getAsJsonArray();
		}
		else
		{
			throw new JsonParseException("not an export");
		}
		for (Trigger t : parseStrict(gson.toJson(triggerArray)))
		{
			t.groupId = t.groupId == null ? null : idMap.get(t.groupId);
			out.triggers.add(t);
		}
		return out;
	}

	private List<TriggerGroup> parseGroups(JsonArray array)
	{
		List<TriggerGroup> out = new ArrayList<>();
		if (array == null)
		{
			return out;
		}
		List<TriggerGroup> list = gson.fromJson(array, new TypeToken<List<TriggerGroup>>()
		{
		}.getType());
		if (list != null)
		{
			for (TriggerGroup g : list)
			{
				if (g != null)
				{
					if (g.id == null) g.id = UUID.randomUUID().toString();
					if (g.name == null) g.name = "Group";
					out.add(g);
				}
			}
		}
		return out;
	}

	/** @throws JsonParseException on bad input when called for an import */
	List<Trigger> parseStrict(String json)
	{
		List<Trigger> list = gson.fromJson(json, new TypeToken<List<Trigger>>()
		{
		}.getType());
		List<Trigger> out = new ArrayList<>();
		if (list != null)
		{
			for (Trigger t : list)
			{
				if (t != null && t.type != null)
				{
					sanitize(t);
					out.add(t);
				}
			}
		}
		return out;
	}

	private List<Trigger> parse(String json)
	{
		if (json == null || json.isEmpty())
		{
			return Collections.emptyList();
		}
		try
		{
			return parseStrict(json);
		}
		catch (JsonParseException | IllegalStateException ex)
		{
			log.warn("Could not read Custom Blackout triggers", ex);
			return Collections.emptyList();
		}
	}

	private static void sanitize(Trigger t)
	{
		Trigger d = new Trigger();
		if (t.name == null) t.name = d.name;
		if (t.effect == null) t.effect = d.effect;
		if (t.text == null) t.text = "";
		if (t.skillFilter == null) t.skillFilter = "";
		if (t.animMatch == null) t.animMatch = t.anyAnimation ? Trigger.AnimMatch.ANYTHING : Trigger.AnimMatch.ACTIVITIES;
		t.saved = new CopyOnWriteArrayList<>(t.saved == null ? new ArrayList<>() : t.saved);
		t.saved.removeIf(s -> s == null || s.animation == -1);
		for (Trigger.SavedActivity s : t.saved)
		{
			if (s.name == null) s.name = "Activity";
		}
		if (t.sustainTicks < 1) t.sustainTicks = 3;
		if (t.chatFilter == null) t.chatFilter = d.chatFilter;
		if (t.skill == null) t.skill = d.skill;
		if (t.levelType == null) t.levelType = d.levelType;
		if (t.compare == null) t.compare = d.compare;
		if (t.spawnKind == null) t.spawnKind = d.spawnKind;
		if (t.inventoryMode == null) t.inventoryMode = d.inventoryMode;
		// Copy-on-write: the panel edits this list while the client thread reads it
		t.activities = new CopyOnWriteArrayList<>(t.activities == null ? new ArrayList<>() : t.activities);
		t.activities.removeIf(java.util.Objects::isNull);
		if (t.type == Trigger.Type.ANIMATION && !t.text.trim().isEmpty())
		{
			// Older versions took typed animation ids; turn them into activities from the fixed list
			for (int id : t.ids())
			{
				SkillingActivity a = SkillingActivity.of(id);
				if (a != null && !t.activities.contains(a))
				{
					t.activities.add(a);
				}
			}
			t.text = "";
		}
		t.lastActiveTick = Integer.MIN_VALUE / 2;
		t.latched = false;
	}

	// ---------------- state ----------------

	void reset()
	{
		lastXp.clear();
		lastXpTick.clear();
		combatTarget = null;
		lastBusyTick = tick;
		for (Trigger t : triggers)
		{
			t.lastActiveTick = Integer.MIN_VALUE / 2;
			t.latched = false;
		}
	}

	/** Whether this trigger is currently applying its effect. */
	boolean isActive(Trigger t)
	{
		if (!isEnabled(t))
		{
			return false;
		}
		if (t.isEvent() && t.effect == Trigger.Effect.START && t.holdTicks == 0)
		{
			return t.latched;
		}
		int since = tick - t.lastActiveTick;
		return t.isEvent() ? since < Math.max(1, t.holdTicks) : since <= t.holdTicks;
	}

	boolean isBlackout()
	{
		for (Trigger t : triggers)
		{
			if (t.effect == Trigger.Effect.START && isActive(t))
			{
				return true;
			}
		}
		return false;
	}

	boolean isSuppressed()
	{
		for (Trigger t : triggers)
		{
			if (t.effect == Trigger.Effect.STOP && isActive(t))
			{
				return true;
			}
		}
		return false;
	}

	private void fire(Trigger t)
	{
		t.lastActiveTick = tick;
		if (t.effect == Trigger.Effect.START)
		{
			if (t.holdTicks == 0)
			{
				t.latched = true;
			}
		}
		else
		{
			// A Stop event ends every latched "until stopped" blackout
			for (Trigger other : triggers)
			{
				other.latched = false;
			}
		}
	}

	private void fireMatching(Trigger.Type type, Predicate<Trigger> test)
	{
		for (Trigger t : triggers)
		{
			if (t.type == type && isEnabled(t) && test.test(t))
			{
				fire(t);
			}
		}
	}

	// ---------------- per-tick conditions ----------------

	void onTick(Player me)
	{
		tick++;
		if (me == null)
		{
			combatTarget = null;
			return;
		}
		int anim = me.getAnimation();
		currentAnimation = anim;
		if (anim != -1)
		{
			lastAnimation = anim;
		}
		boolean animating = anim != -1;
		if (animating)
		{
			// A new streak starts after at least 2 idle ticks; 1-tick gaps between actions don't break it
			if (idleRun >= 2)
			{
				streakStart = tick;
			}
			idleRun = 0;
		}
		else
		{
			idleRun++;
		}
		boolean moving = me.getPoseAnimation() != me.getIdlePoseAnimation();
		if (animating || moving)
		{
			lastBusyTick = tick;
		}

		Actor target = null;
		for (Trigger t : triggers)
		{
			if (t.isEvent() || !isEnabled(t))
			{
				continue;
			}
			boolean on;
			switch (t.type)
			{
				case NPC_COMBAT:
				{
					NPC npc = findCombatTarget(client, me, n -> t.matchesName(n.getName()), t.includeAttackers);
					on = npc != null;
					if (on && t.effect == Trigger.Effect.START)
					{
						target = npc;
					}
					break;
				}
				case SKILLING:
					on = isSkilling(t);
					break;
				case STAT:
					on = t.compare.test(level(t), t.value);
					break;
				case INVENTORY:
					on = checkInventory(t);
					break;
				case LOCATION:
				{
					WorldPoint wp = me.getWorldLocation();
					on = wp != null && wp.getPlane() == t.plane
						&& Math.max(Math.abs(wp.getX() - t.x), Math.abs(wp.getY() - t.y)) <= t.radius;
					break;
				}
				case ANIMATION:
				{
					switch (t.animMatch)
					{
						case ANYTHING:
							on = anim != -1 && isSustained(t);
							break;
						case SAVED:
							on = savedName(t, anim) != null;
							break;
						default:
							on = anim != -1 && matchesActivity(t, anim);
					}
					break;
				}
				case IDLE:
					on = tick - lastBusyTick >= Math.max(1, t.value);
					break;
				default:
					on = false;
			}
			if (on)
			{
				t.lastActiveTick = tick;
			}
		}
		if (target != null)
		{
			combatTarget = target;
		}
		else if (!isBlackout())
		{
			combatTarget = null;
		}
	}

	/** Keep-doing-anything: animating long enough, and (if skills are set) gaining XP in one of them. */
	private boolean isSustained(Trigger t)
	{
		if (tick - streakStart + 1 < Math.max(1, t.sustainTicks))
		{
			return false;
		}
		Set<Skill> skills = parseSkills(t.skillFilter == null ? "" : t.skillFilter);
		if (skills.isEmpty())
		{
			return true;
		}
		for (Skill s : skills)
		{
			Integer last = lastXpTick.get(s);
			if (last != null && last >= streakStart - 1) // same 1-tick offset as isSkilling
			{
				return true;
			}
		}
		return false;
	}

	/** Name of the saved activity this animation matches, or null. */
	static String savedName(Trigger t, int anim)
	{
		if (anim == -1)
		{
			return null;
		}
		for (Trigger.SavedActivity s : t.saved)
		{
			if (s != null && s.animation == anim)
			{
				return s.name;
			}
		}
		return null;
	}

	private static boolean matchesActivity(Trigger t, int anim)
	{
		for (SkillingActivity a : t.activities)
		{
			if (a != null && a.matches(anim))
			{
				return true;
			}
		}
		return false;
	}

	static NPC findCombatTarget(Client client, Player me, Predicate<NPC> matches, boolean includeAttackers)
	{
		Actor interacting = me.getInteracting();
		if (interacting instanceof NPC && !((NPC) interacting).isDead() && matches.test((NPC) interacting))
		{
			return (NPC) interacting;
		}
		if (includeAttackers)
		{
			WorldView wv = client.getTopLevelWorldView();
			if (wv != null)
			{
				for (NPC npc : wv.npcs())
				{
					if (npc != null && npc.getInteracting() == me && !npc.isDead() && matches.test(npc))
					{
						return npc;
					}
				}
			}
		}
		return null;
	}

	private boolean isSkilling(Trigger t)
	{
		int best = Integer.MAX_VALUE;
		for (Skill s : parseSkills(t.text))
		{
			Integer last = lastXpTick.get(s);
			if (last != null)
			{
				best = Math.min(best, tick - last);
			}
		}
		// XP (StatChanged) arrives before that tick's GameTick bumps the counter, so a drop
		// from this game tick reads as 1 tick old here. Linger keeps it on between drops.
		return best <= 1;
	}

	private int level(Trigger t)
	{
		int boosted = client.getBoostedSkillLevel(t.skill);
		int real = client.getRealSkillLevel(t.skill);
		switch (t.levelType)
		{
			case REAL:
				return real;
			case BOOST:
				return boosted - real;
			default:
				return boosted;
		}
	}

	private boolean checkInventory(Trigger t)
	{
		ItemContainer inv = client.getItemContainer(INVENTORY_ID);
		int used = 0;
		int matching = 0;
		if (inv != null)
		{
			for (Item item : inv.getItems())
			{
				if (item.getId() < 0 || item.getQuantity() <= 0)
				{
					continue;
				}
				used++;
				if (t.inventoryMode == Trigger.InventoryMode.ITEM_COUNT
					&& t.matchesName(itemManager.getItemComposition(item.getId()).getName()))
				{
					matching += item.getQuantity();
				}
			}
		}
		switch (t.inventoryMode)
		{
			case FULL:
				return used >= 28;
			case EMPTY:
				return used == 0;
			default:
				return t.compare.test(matching, t.value);
		}
	}

	static Set<Skill> parseSkills(String text)
	{
		Set<Skill> parsed = EnumSet.noneOf(Skill.class);
		for (String part : text.split(","))
		{
			String s = part.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
			if (s.isEmpty())
			{
				continue;
			}
			if (s.equals("RC") || s.equals("RUNECRAFTING"))
			{
				s = "RUNECRAFT";
			}
			else if (s.equals("HP"))
			{
				s = "HITPOINTS";
			}
			try
			{
				parsed.add(Skill.valueOf(s));
			}
			catch (IllegalArgumentException ignored)
			{
			}
		}
		return parsed;
	}

	// ---------------- events ----------------

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		Skill skill = e.getSkill();
		Integer previous = lastXp.put(skill, e.getXp());
		if (previous == null || e.getXp() <= previous)
		{
			return; // first value after login is the client loading stats
		}
		lastXpTick.put(skill, tick);
		fireMatching(Trigger.Type.XP_DROP, t -> parseSkills(t.text).contains(skill));
	}

	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		String msg = Text.removeTags(e.getMessage());
		fireMatching(Trigger.Type.GAME_MESSAGE, t -> t.chatFilter.accepts(e.getType()) && t.matchesWhole(msg));
	}

	@Subscribe
	public void onNotificationFired(NotificationFired e)
	{
		String msg = Text.removeTags(e.getMessage());
		fireMatching(Trigger.Type.NOTIFICATION, t -> t.matchesWhole(msg));
	}

	@Subscribe
	public void onOverheadTextChanged(OverheadTextChanged e)
	{
		String msg = Text.removeTags(e.getOverheadText());
		fireMatching(Trigger.Type.OVERHEAD_TEXT, t -> t.matchesWhole(msg));
	}

	private void spawn(Trigger.SpawnKind kind, boolean despawn, String name)
	{
		if (name == null)
		{
			return;
		}
		fireMatching(Trigger.Type.SPAWNED, t -> t.spawnKind == kind && t.despawn == despawn && t.matchesName(name));
	}

	private boolean wantsSpawn(Trigger.SpawnKind kind)
	{
		for (Trigger t : triggers)
		{
			if (t.type == Trigger.Type.SPAWNED && t.spawnKind == kind && isEnabled(t))
			{
				return true;
			}
		}
		return false;
	}

	private String objectName(int id)
	{
		ObjectComposition def = client.getObjectDefinition(id);
		return def == null ? null : def.getName();
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned e)
	{
		spawn(Trigger.SpawnKind.NPC, false, e.getNpc().getName());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		spawn(Trigger.SpawnKind.NPC, true, e.getNpc().getName());
	}

	@Subscribe
	public void onPlayerSpawned(PlayerSpawned e)
	{
		spawn(Trigger.SpawnKind.PLAYER, false, e.getPlayer().getName());
	}

	@Subscribe
	public void onPlayerDespawned(PlayerDespawned e)
	{
		spawn(Trigger.SpawnKind.PLAYER, true, e.getPlayer().getName());
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned e)
	{
		if (wantsSpawn(Trigger.SpawnKind.OBJECT))
		{
			spawn(Trigger.SpawnKind.OBJECT, false, objectName(e.getGameObject().getId()));
		}
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned e)
	{
		if (wantsSpawn(Trigger.SpawnKind.OBJECT))
		{
			spawn(Trigger.SpawnKind.OBJECT, true, objectName(e.getGameObject().getId()));
		}
	}

	@Subscribe
	public void onWallObjectSpawned(WallObjectSpawned e)
	{
		if (wantsSpawn(Trigger.SpawnKind.OBJECT))
		{
			spawn(Trigger.SpawnKind.OBJECT, false, objectName(e.getWallObject().getId()));
		}
	}

	@Subscribe
	public void onWallObjectDespawned(WallObjectDespawned e)
	{
		if (wantsSpawn(Trigger.SpawnKind.OBJECT))
		{
			spawn(Trigger.SpawnKind.OBJECT, true, objectName(e.getWallObject().getId()));
		}
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned e)
	{
		if (wantsSpawn(Trigger.SpawnKind.ITEM))
		{
			spawn(Trigger.SpawnKind.ITEM, false, itemManager.getItemComposition(e.getItem().getId()).getName());
		}
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned e)
	{
		if (wantsSpawn(Trigger.SpawnKind.ITEM))
		{
			spawn(Trigger.SpawnKind.ITEM, true, itemManager.getItemComposition(e.getItem().getId()).getName());
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState s = e.getGameState();
		if (s == GameState.LOGIN_SCREEN || s == GameState.HOPPING || s == GameState.CONNECTION_LOST)
		{
			reset();
		}
	}
}
