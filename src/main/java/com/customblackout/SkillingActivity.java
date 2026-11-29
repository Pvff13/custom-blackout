package com.customblackout;

import java.util.Arrays;

/**
 * Fixed list of skilling activities and their player animations, for the Animating trigger.
 * Players pick activities from this list; they can't enter animation ids themselves
 * (Plugin Hub rule against player-provided ids). Values taken from RuneLite's AnimationID.
 */
enum SkillingActivity
{
	WOODCUTTING("Woodcutting", new int[]{
		879, 877, 875, 873, 871, 869, 867, 8303, 2846, 24, 2117, 7264,
		8324, 8778, 10064, 10065, 10066, 10067, 10068, 10069, 10070, 10071, 10072, 10073,
		10074, 3291, 3290, 3289, 3288, 3287, 3286, 3285, 8305, 3292, 23, 2116,
		8777, 7266, 8323, 8327, 8780, 10517, 10518, 10519, 10520, 10521, 10522, 10523,
		10524, 10525, 10526, 10527
	}),
	MINING("Mining", new int[]{
		625, 626, 627, 3873, 629, 628, 624, 8313, 7139, 642, 8346, 8887,
		4482, 7283, 8347, 8787, 8788, 8789, 6753, 6754, 6755, 3866, 6757, 6756,
		6752, 8312, 6758, 335, 8344, 8886, 4481, 7282, 8345, 8786, 6747, 6748,
		6749, 6108, 6751, 6750, 6746, 8314, 7140, 643, 8349, 8888, 4483, 7284,
		8350, 7201, 7202
	}),
	FISHING("Fishing", new int[]{
		620, 621, 623, 619, 618, 5108, 7401, 88, 7402, 8336, 8784, 622,
		1193, 7553, 8969, 7151, 6709, 6703, 6704, 6705, 6706, 6707, 6708, 6710,
		6711, 8188, 8189, 8190, 8191, 8192, 8193, 6932, 9350
	}),
	COOKING("Cooking", new int[]{
		897, 896, 7529
	}),
	FIREMAKING("Firemaking", new int[]{
		733, 10563, 10564, 10565, 10566, 10567, 10568, 10569, 10570, 10571, 10572, 10573
	}),
	FLETCHING("Fletching", new int[]{
		1248, 4436, 4437, 4438, 4439, 4440, 4441, 4442, 7860, 6678, 6684, 6679,
		6685, 6680, 6686, 6681, 6687, 6682, 6688, 6683, 6689, 8472, 8473, 8474,
		8475, 8476, 8477, 8478, 8479, 8480, 8481
	}),
	CRAFTING("Crafting", new int[]{
		890, 891, 892, 888, 889, 887, 886, 6295, 1249, 884, 894, 883,
		24975, 2270, 11099, 7531
	}),
	SMITHING("Smithing", new int[]{
		899, 827, 898, 8911
	}),
	HERBLORE("Herblore", new int[]{
		364, 5249, 363, 11644, 11639, 11634, 11604
	}),
	MAGIC("Magic", new int[]{
		726, 4068, 931, 719, 720, 721, 4462, 4413, 4432, 6298, 4412, 7118,
		8977
	}),
	CONSTRUCTION("Construction", new int[]{
		3676, 8912
	}),
	FARMING("Farming", new int[]{
		2280, 2281, 2282, 2283, 2288, 2291, 2292, 7699, 830
	}),
	HUNTER("Hunter", new int[]{
		5208, 5215, 7259, 5207
	}),
	THIEVING("Thieving", new int[]{
		11075
	});

	private final String label;
	private final int[] animations;

	SkillingActivity(String label, int[] animations)
	{
		this.label = label;
		this.animations = animations;
	}

	boolean matches(int animation)
	{
		for (int a : animations)
		{
			if (a == animation)
			{
				return true;
			}
		}
		return false;
	}

	/** The activity an animation belongs to, or null. */
	static SkillingActivity of(int animation)
	{
		if (animation == -1)
		{
			return null;
		}
		return Arrays.stream(values()).filter(a -> a.matches(animation)).findFirst().orElse(null);
	}

	@Override
	public String toString()
	{
		return label;
	}
}
