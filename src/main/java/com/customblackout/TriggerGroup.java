package com.customblackout;

import java.util.UUID;

/** A named set of triggers that can be switched on and off together. */
public class TriggerGroup
{
	String id = UUID.randomUUID().toString();
	String name = "New group";
	boolean enabled = true;
	boolean collapsed = false;
}
