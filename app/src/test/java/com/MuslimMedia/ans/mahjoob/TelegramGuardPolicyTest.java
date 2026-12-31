package com.MuslimMedia.ans.mahjoob;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TelegramGuardPolicyTest {
	@Test
	public void recognizesTelegramDomainsButNotLookalikes() {
		assertTrue(TelegramGuardPolicy.isTelegramUrl("https://web.telegram.org/a/"));
		assertTrue(TelegramGuardPolicy.isTelegramUrl("https://t.me/channelname"));
		assertFalse(TelegramGuardPolicy.isTelegramUrl("https://telegram.org.attacker.invalid/"));
		assertFalse(TelegramGuardPolicy.isTelegramUrl("javascript:alert(1)"));
	}

	@Test
	public void recognizesFirstPartyTelegramStaticAssetsButNotLookalikes() {
		assertTrue(TelegramGuardPolicy.isTelegramAssetHost("telegram.org"));
		assertTrue(TelegramGuardPolicy.isTelegramAssetHost("assets.telegram.org"));
		assertTrue(TelegramGuardPolicy.isTelegramAssetHost("t.me"));
		assertTrue(TelegramGuardPolicy.isTelegramAssetHost("telegram.me"));
		assertTrue(TelegramGuardPolicy.isTelegramAssetHost("cdn.telegram.me"));
		assertTrue(TelegramGuardPolicy.isTelegramAssetHost("telegram-cdn.org"));
		assertFalse(TelegramGuardPolicy.isTelegramAssetHost("telegram.org.attacker.invalid"));
		assertFalse(TelegramGuardPolicy.isTelegramAssetHost("attacker.invalid"));
	}

	@Test
	public void onlyAllowsHttpsTelegramSubresourcesAndNeverMainFrame() {
		assertTrue(TelegramGuardPolicy.canLoadTelegramSubresource(
				"telegram.org", "https", false));
		assertTrue(TelegramGuardPolicy.canLoadTelegramSubresource(
				"t.me", "https", false));
		assertTrue(TelegramGuardPolicy.canLoadTelegramSubresource(
				"telegram.me", "https", false));
		assertFalse(TelegramGuardPolicy.canLoadTelegramSubresource(
				"telegram.org", "https", true));
		assertFalse(TelegramGuardPolicy.canLoadTelegramSubresource(
				"t.me", "https", true));
		assertFalse(TelegramGuardPolicy.canLoadTelegramSubresource(
				"telegram.org", "http", false));
		assertFalse(TelegramGuardPolicy.canLoadTelegramSubresource(
				"attacker.invalid", "https", false));
	}

	@Test
	public void mapsPublicInviteLinksToTelegramWebAndRejectsUnsupportedRoutes() {
		assertEquals("https://web.telegram.org/a/#@channelname",
				TelegramGuardPolicy.getTelegramWebUrl("https://t.me/channelname"));
		assertEquals("https://web.telegram.org/a/#@channelname",
				TelegramGuardPolicy.getTelegramWebUrl("https://t.me/s/channelname/123"));
		assertEquals("https://web.telegram.org/k/#@channelname",
				TelegramGuardPolicy.getTelegramWebUrl("https://web.telegram.org/k/#@channelname"));
		assertEquals("https://web.telegram.org/a/",
				TelegramGuardPolicy.getTelegramWebUrl("https://t.me/+privateInvite"));
		assertEquals("https://web.telegram.org/a/",
				TelegramGuardPolicy.getTelegramWebUrl("https://example.com/channelname"));
	}

	@Test
	public void onlyOpensPublicUsernameLinks() {
		assertTrue(TelegramGuardPolicy.isPublicTelegramChannelLink("https://t.me/channelname"));
		assertTrue(TelegramGuardPolicy.isPublicTelegramChannelLink("https://web.telegram.org/a/#@channelname"));
		assertFalse(TelegramGuardPolicy.isPublicTelegramChannelLink("https://t.me/+privateInvite"));
		assertFalse(TelegramGuardPolicy.isPublicTelegramChannelLink("https://example.com/channelname"));
	}

	@Test
	public void blankPageRecoveryStopsAfterReloadAndVariantSwitch() {
		assertEquals(TelegramGuardPolicy.BlankPageRecovery.RELOAD,
				TelegramGuardPolicy.nextBlankPageRecovery(0));
		assertEquals(TelegramGuardPolicy.BlankPageRecovery.SWITCH_VARIANT,
				TelegramGuardPolicy.nextBlankPageRecovery(1));
		assertEquals(TelegramGuardPolicy.BlankPageRecovery.STOP,
				TelegramGuardPolicy.nextBlankPageRecovery(2));
	}
}
