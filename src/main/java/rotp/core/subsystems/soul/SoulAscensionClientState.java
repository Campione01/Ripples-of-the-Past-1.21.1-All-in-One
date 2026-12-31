package rotp.core.subsystems.soul;

/**
 * The decisions of 1.16 ControllerSoul, without the client classes they act on: whether the client follows its player's
 * soul with the camera, whether it holds the vanilla death screen back, whether the player may skip the ascension or asks
 * to, and how long it keeps its dead player's body. The client keeps one instance and calls it once a tick and whenever a
 * death screen would open.
 */
public final class SoulAscensionClientState {
	/**
	 * The last way out, 40 seconds: so many ticks with a soul awaited, or followed while its life does not run on, end
	 * the hold. Later than the server's (SoulRespawnHold), whose word normally ends it.
	 */
	private static final int STALLED_TICKS = SoulRespawnHold.STALLED_TICKS + 200;
	// LocalPlayer.tickDeath removes the body at 20
	private static final int KEPT_DEATH_TIME = 18;

	private boolean followingSoul;
	private boolean firstDeathFrame;
	private boolean soulEntityWaiting;
	private boolean killSeen;
	private boolean deathSeen;
	// 1.16 kept its playerSoulEntity until the player lived again
	private boolean soulCame;
	private int life = Integer.MAX_VALUE;
	private int stalled;
	private boolean gaveUp;
	private boolean skipAsked;
	private boolean jumpSeenUp;

	public void reset() {
		followingSoul = false;
		newLife();
		firstDeathFrame = false;
	}

	/**
	 * Once a client tick, after the client has looked for its player's soul.
	 * <p>
	 * In the tick its player dies the server spawns the soul, puts the camera on it and sends the kill; the player's
	 * health of 0 only follows with the server's next tick. The client ticks in between belong to the death: like 1.16,
	 * which followed the soul from its spawn whatever the health, the client follows a live soul of its player before it
	 * has seen the player die.
	 *
	 * @param ownSoulLives the soul the client found, or already follows, is in the level and its player's
	 * @param soulLife the ticks left of that soul's life
	 */
	public void tick(boolean ownSoulLives, int soulLife, boolean playerDead, boolean playerSpectator) {
		followingSoul = ownSoulLives && !playerSpectator && !gaveUp;
		if (playerDead) {
			deathSeen = true;
		}
		// a new life: alive after the death was seen (respawned or revived), alive with neither a kill nor a soul, or alive
		// after a soul ended, which the server does that early only for a player revived in the tick it died
		else if (deathSeen || !followingSoul && (!killSeen || soulCame)) {
			newLife();
		}
		if (followingSoul) {
			soulCame = true;
		}
		if (playerSpectator || playerDead && soulCame) {
			soulEntityWaiting = false;
		}
		countStalled(soulLife);
	}

	private void newLife() {
		firstDeathFrame = true;
		soulEntityWaiting = false;
		killSeen = false;
		deathSeen = false;
		soulCame = false;
		skipAsked = false;
		startCount();
	}

	private void startCount() {
		life = Integer.MAX_VALUE;
		stalled = 0;
		gaveUp = false;
	}

	private void countStalled(int soulLife) {
		if (followingSoul && soulLife < life) {
			if (life == Integer.MAX_VALUE) {
				stalled = 0;
			}
			life = soulLife;
		}
		else if ((followingSoul || soulEntityWaiting) && ++stalled > STALLED_TICKS) {
			gaveUp = true;
			followingSoul = false;
			soulEntityWaiting = false;
		}
	}

	public boolean followsSoul() {
		return followingSoul;
	}

	/**
	 * A death screen is about to open. The first one of a death waits for the soul when the server said one will spawn;
	 * once the soul is gone (or none came) the vanilla death screen opens, as in 1.16.
	 *
	 * @param soulCamera the camera is on the player's live soul right now
	 * @return true to hold the death screen back
	 */
	public boolean holdsDeathScreen(boolean soulCamera, boolean willSoulSpawn) {
		killSeen = true;
		// a soul on the camera at the kill has come, also when it is gone before the client ticks again (a stall as long as
		// its life, or a revival in the tick of the death on a client that runs several ticks a frame)
		if (soulCamera) {
			soulCame = true;
		}
		if (!soulEntityWaiting && firstDeathFrame && willSoulSpawn) {
			soulEntityWaiting = true;
			firstDeathFrame = false;
		}
		return soulCamera && !gaveUp || soulEntityWaiting;
	}

	public boolean awaitsSoul() {
		return soulEntityWaiting;
	}

	/** The server said that no soul comes, or none any more. */
	public void stopWaiting() {
		soulEntityWaiting = false;
	}

	/**
	 * The server refused to let the dead player respawn, because their soul has not ended there: this client, which had
	 * lost it or given it up, waits again, for the soul or for the server's word.
	 */
	public void soulStillRises() {
		soulEntityWaiting = true;
		firstDeathFrame = false;
		soulCame = false;
		startCount();
	}

	/**
	 * Once a client tick: whether the client now asks the server to let its player go on, once a death. Only a new press
	 * of the jump key asks (1.16 took a held one too): the key has to have been up while the player saw from their soul and
	 * no screen was open. Many die in a jump, and what is typed into the chat is none.
	 *
	 * @param canSkip the server allows it, and the camera is on the player's live soul
	 * @param jumpClicked the key was pressed since the last tick, also when it is up again
	 */
	public boolean asksToSkip(boolean canSkip, boolean jumpDown, boolean jumpClicked, boolean screenOpen) {
		boolean ready = canSkip && !skipAsked && !screenOpen;
		boolean asks = ready && jumpSeenUp && (jumpDown || jumpClicked);
		jumpSeenUp = ready && !jumpDown;
		skipAsked |= asks;
		return asks;
	}

	/** As in 1.16 the line goes with the jump, before the server has answered. */
	public boolean showsSkipLine(boolean canSkip) {
		return canSkip && !skipAsked;
	}

	/** 1.16 kept the dead player's body for the whole death, behind the death screen too. */
	public int keptDeathTime(boolean playerDead, int deathTime) {
		return playerDead ? Math.min(deathTime, KEPT_DEATH_TIME) : deathTime;
	}
}
