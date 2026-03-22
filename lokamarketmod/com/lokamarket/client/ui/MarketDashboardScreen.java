package com.lokamarket.client.ui;

import com.lokamarket.client.MarketTrackerService;
import com.lokamarket.client.config.LokaMarketSettingsScreen;
import com.lokamarket.client.data.LokaMarketSettings;
import com.lokamarket.client.model.ItemMarketStats;
import com.lokamarket.client.model.LokaPlayerProfile;
import com.lokamarket.client.model.MarketSnapshot;
import com.lokamarket.client.model.PlayerMarketEntry;
import com.lokamarket.client.model.PricePoint;
import com.lokamarket.client.model.RecentSaleEntry;
import com.mojang.authlib.GameProfile;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.ToDoubleFunction;
import net.minecraft.class_11909;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_7532;
import net.minecraft.class_8685;

public class MarketDashboardScreen extends class_437 {
	private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(ZoneId.systemDefault());
	private static final String STROMGARDE_URL = "https://stromgardebot.com/";
	private static final int BG          = 0xF00C1118;
	private static final int HEADER      = 0xF01E2B3A;
	private static final int PANEL       = 0xF01A2431;
	private static final int CARD        = 0xF02F435B;
	private static final int CARD_HOVER  = 0xF03F5B7B;
	private static final int CARD_SELECTED = 0xF04B6C90;
	private static final int GOLD        = 0xFFF1C15E;
	private static final int WHITE       = 0xFFF8FBFF;
	private static final int SOFT        = 0xFFD1E0EE;
	private static final int MUTED       = 0xFF98AFC3;
	private static final int RED         = 0xFFFF8D8D;
	private static final int GREEN       = 0xFF7EE2A3;
	private static final int BLUE        = 0xFF67BCFF;
	private static final int ASK         = 0xFFFFD05D;
	private static final int BID         = 0xFF76E3A1;
	private static final int AVERAGE     = 0xFF8DD6C9;
	private static final int JUMP        = 0xFFFF9A70;
	private static final double DEFAULT_MARKET_TAX = 0.05D;
	private static final int GRAPH_SELECTOR_ROWS   = 10;
	private static final int SELLER_ROW_HEIGHT     = 46;

	// Graph animation
	private float  graphAnimProgress  = 0.0f;
	private long   graphAnimStartMs   = 0L;
	private static final long GRAPH_ANIM_DURATION_MS = 900L;
	private String lastAnimatedType   = null;

	private final MarketTrackerService marketService;
	private final Map<UUID, CompletableFuture<Optional<class_8685>>> skinCache = new HashMap<>();
	private Tab        activeTab     = Tab.OVERVIEW;
	private GraphRange activeRange   = GraphRange.fromKey(LokaMarketSettings.get().normalizedGraphRange());
	private String     selectedType;
	private String     selectedSellerId;
	private List<String> graphItems  = List.of();
	private final List<RowBounds> sellerRows = new ArrayList<>();
	private int sellerScroll;
	private int graphScroll;
	private class_342 searchBox;

	// Networth lookup
	private class_342 networthSearchBox;
	private String networthQuery      = "";
	private String networthResult     = null;
	private String networthPlayerName = "";
	private String networthTown       = "";
	private String networthRank       = "";
	private boolean networthSearching = false;
	private String networthError      = null;

	public MarketDashboardScreen(MarketTrackerService marketService) {
		super(class_2561.method_43470("Loka Market Dashboard"));
		this.marketService = marketService;
	}

	@Override
	protected void method_25426() {
		activeRange = GraphRange.fromKey(LokaMarketSettings.get().normalizedGraphRange());
		rebuildState();
		if (field_22787 != null && marketService.snapshot() == null) {
			marketService.refresh(field_22787, false);
			marketService.requestRecentSales(field_22787);
		}
		method_37067();

		// Four tabs
		int cx = field_22789 / 2;
		method_37063(tabButton(Tab.OVERVIEW,  cx - 264, 18));
		method_37063(tabButton(Tab.GRAPHS,    cx - 132, 18));
		method_37063(tabButton(Tab.SELLERS,   cx + 0,   18));
		method_37063(tabButton(Tab.NETWORTH,  cx + 132, 18));

		method_37063(class_4185.method_46430(class_2561.method_43470("Refresh"),
			b -> marketService.refresh(field_22787, true))
			.method_46434(field_22789 - 126, 18, 108, 20).method_46431());
		method_37063(class_4185.method_46430(class_2561.method_43470("Settings"),
			b -> field_22787.method_1507(new LokaMarketSettingsScreen(this)))
			.method_46434(field_22789 - 126, 42, 108, 20).method_46431());
		method_37063(class_4185.method_46430(class_2561.method_43470("stromgardebot.com"),
			b -> openExternalLink())
			.method_46434(field_22789 - 166, field_22790 - 34, 148, 20).method_46431());

		// Graph search box
		searchBox = new class_342(field_22793, field_22789 - 260, 430, 222, 20, class_2561.method_43470("Search items"));
		searchBox.method_1880(80);
		searchBox.method_1863(v -> {
			graphScroll = 0;
			List<String> f = filteredGraphItems();
			if (!f.contains(selectedType)) selectedType = f.isEmpty() ? null : f.get(0);
		});
		method_37063(searchBox);

		// Networth search box + button
		networthSearchBox = new class_342(field_22793, field_22789 / 2 - 120, 160, 240, 20, class_2561.method_43470("Enter player name..."));
		networthSearchBox.method_1880(32);
		method_37063(networthSearchBox);
		method_37063(class_4185.method_46430(class_2561.method_43470("Search"),
			b -> startNetworthSearch())
			.method_46434(field_22789 / 2 + 126, 160, 60, 20).method_46431());
	}

	private class_4185 tabButton(Tab tab, int x, int y) {
		return class_4185.method_46430(class_2561.method_43470(tab.label), b -> {
			activeTab = tab;
			if (tab == Tab.GRAPHS)  graphScroll  = 0;
			if (tab == Tab.SELLERS) sellerScroll = 0;
		}).method_46434(x, y, 124, 20).method_46431();
	}

	@Override
	public void method_25394(class_332 g, int mouseX, int mouseY, float partialTick) {
		method_52752(g);
		drawChrome(g);

		boolean isGraph    = activeTab == Tab.GRAPHS;
		boolean isNetworth = activeTab == Tab.NETWORTH;
		if (searchBox      != null) { searchBox.method_1862(isGraph);    searchBox.method_1888(isGraph); }
		if (networthSearchBox != null) { networthSearchBox.method_1862(isNetworth); networthSearchBox.method_1888(isNetworth); }

		super.method_25394(g, mouseX, mouseY, partialTick);
		MarketSnapshot snapshot = marketService.snapshot();
		drawHeaderText(g);
		g.method_51439(field_22793, class_2561.method_43470("Status: " + marketService.statusLine()), 28, 90, SOFT, false);

		if (snapshot == null && activeTab != Tab.NETWORTH) { drawEmpty(g); return; }
		switch (activeTab) {
			case OVERVIEW  -> renderOverview(g, snapshot);
			case GRAPHS    -> renderGraphs(g, snapshot, partialTick);
			case SELLERS   -> renderSellers(g, mouseX, mouseY);
			case NETWORTH  -> renderNetworth(g);
		}
	}

	// ──────── Chrome ────────
	private void drawChrome(class_332 g) {
		g.method_25294(0, 0, field_22789, field_22790, 0xF0080B12);
		g.method_25294(10, 10, field_22789 - 10, field_22790 - 10, BG);
		g.method_25294(10, 10, field_22789 - 10, 76, HEADER);
		g.method_25294(10, 76, field_22789 - 10, 79, 0xFF476989);
	}

	private void drawHeaderText(class_332 g) {
		g.method_27534(field_22793, field_22785, field_22789 / 2, 50, GOLD);
		g.method_27534(field_22793, class_2561.method_43470("Live market, saved graph history, and seller details"), field_22789 / 2, 64, SOFT);
	}

	private void drawEmpty(class_332 g) {
		int x = 28, y = 114;
		g.method_25294(x, y, field_22789 - 28, field_22790 - 28, PANEL);
		g.method_51439(field_22793, class_2561.method_43470("Loading market data..."), x + 18, y + 18, GOLD, false);
		String error = marketService.lastError();
		if (error != null) g.method_51439(field_22793, class_2561.method_43470("Last API error: " + error), x + 18, y + 40, RED, false);
		g.method_51439(field_22793, class_2561.method_43470("If the API is slow or rate limited, the boards will fill in after a refresh."), x + 18, y + 68, WHITE, false);
		drawMiniCard(g, x + 18,  y + 124, 270, 92, "Overview",          "Most expensive\nLowest value\nBest flip");
		drawMiniCard(g, x + 306, y + 124, 270, 92, "Graphs",            "24h / 7d / 14d+\nSearch all items\nAnimated price line");
		drawMiniCard(g, x + 594, y + 124, 270, 92, "Potential Revenue", "Top sellers\nSkin + town shown\nPotential market earnings");
	}

	private void drawMiniCard(class_332 g, int x, int y, int w, int h, String title, String body) {
		g.method_25294(x, y, x + w, y + h, CARD);
		g.method_25294(x, y, x + w, y + 4, BLUE);
		g.method_51439(field_22793, class_2561.method_43470(title), x + 14, y + 14, WHITE, false);
		String[] lines = body.split("\\n");
		for (int i = 0; i < lines.length; i++)
			g.method_51439(field_22793, class_2561.method_43470(lines[i]), x + 14, y + 32 + (i * 13), SOFT, false);
	}

	// ──────── OVERVIEW ────────
	private void renderOverview(class_332 g, MarketSnapshot snap) {
		int left = 28, top = 114;
		int pw = (field_22789 - 80) / 3;
		drawLeaderboard(g, left,               top, pw, "Most Expensive", snap.mostExpensive(8), s -> MarketSnapshot.shards(s.lowestSale()),         "No expensive listings yet");
		drawLeaderboard(g, left + pw + 12,     top, pw, "Lowest Value",   snap.lowestValue(8),   s -> MarketSnapshot.shards(s.lowestSale()),          "No low-value listings yet");
		drawLeaderboard(g, left + (pw + 12)*2, top, pw, "Best Flip",      snap.bestFlip(8),       s -> MarketSnapshot.shards(s.flipProfit()) + " profit", "No flip entries yet");
	}

	// ──────── GRAPHS ────────
	private void renderGraphs(class_332 g, MarketSnapshot snap, float partialTick) {
		List<String> vis = filteredGraphItems();
		if (selectedType == null && !vis.isEmpty()) selectedType = vis.get(0);
		if (selectedType != null && !vis.contains(selectedType) && !vis.isEmpty()) selectedType = vis.get(0);
		ItemMarketStats sel = selectedType == null ? null : snap.stats().get(selectedType);
		if (sel == null && !vis.isEmpty()) sel = snap.stats().get(vis.get(0));
		if (sel == null) { g.method_51439(field_22793, class_2561.method_43470("No graphable items yet"), 28, 114, WHITE, false); return; }

		// Trigger/advance animation
		if (!sel.type().equals(lastAnimatedType)) {
			lastAnimatedType = sel.type();
			graphAnimStartMs  = System.currentTimeMillis();
			graphAnimProgress = 0.0f;
		}
		long elapsed = System.currentTimeMillis() - graphAnimStartMs;
		graphAnimProgress = Math.min(1.0f, (float) elapsed / GRAPH_ANIM_DURATION_MS);
		float eased = 1.0f - (float) Math.pow(1.0 - graphAnimProgress, 3.0);

		if (field_22787 != null) marketService.requestItemHistory(sel.type(), field_22787);
		List<PricePoint> hist = filterHistory(marketService.historyFor(sel.type()));

		drawGraphPanel(g, 28, 114, field_22789 - 310, 220, sel, hist, eased);
		drawGraphCards(g, 28, 346, field_22789 - 310, sel, hist);
		drawRangePills(g, 28, 380);
		drawGraphSelector(g, field_22789 - 260, 114, 222, sel.type(), snap, vis);
		g.method_51439(field_22793, class_2561.method_43470("Item Search"), field_22789 - 260, 416, GOLD, false);
	}

	private void drawRangePills(class_332 g, int x, int y) {
		int px = x;
		for (GraphRange r : GraphRange.values()) {
			boolean active = r == activeRange;
			int w = field_22793.method_1727(r.label) + 12;
			g.method_25294(px, y, px + w, y + 14, active ? CARD_SELECTED : CARD);
			g.method_51439(field_22793, class_2561.method_43470(r.label), px + 6, y + 3, active ? WHITE : MUTED, false);
			px += w + 4;
		}
	}

	// ──────── POTENTIAL REVENUE (Sellers) ────────
	private void renderSellers(class_332 g, int mx, int my) {
		sellerRows.clear();
		List<PlayerMarketEntry> sellers = marketService.sellerLeaderboard(40);
		if (field_22787 != null)
			for (PlayerMarketEntry s : sellers) marketService.requestPlayerProfile(s.ownerId(), field_22787);
		if (selectedSellerId == null && !sellers.isEmpty()) selectedSellerId = sellers.get(0).ownerId();

		int lx = 28, ly = 114;
		int lw = field_22789 - 306;
		int lh = field_22790 - 44 - ly;
		g.method_25294(lx, ly, lx + lw, ly + lh, PANEL);
		g.method_51439(field_22793, class_2561.method_43470("Potential Revenue"), lx + 14, ly + 14, GOLD, false);
		g.method_51439(field_22793, class_2561.method_43470("(est. net after 5% tax  |  click row to inspect)"), lx + 14, ly + 26, MUTED, false);

		if (sellers.isEmpty()) {
			g.method_51439(field_22793, class_2561.method_43470("No seller data yet – hit Refresh"), lx + 14, ly + 50, WHITE, false);
		} else {
			int vis    = Math.max(1, (lh - 48) / SELLER_ROW_HEIGHT);
			sellerScroll = clamp(sellerScroll, 0, Math.max(0, sellers.size() - vis));
			int ry = ly + 44;
			for (int i = sellerScroll; i < sellers.size() && i < sellerScroll + vis; i++) {
				PlayerMarketEntry e = sellers.get(i);
				boolean sel = e.ownerId().equals(selectedSellerId);
				int rowBg = sel ? CARD_SELECTED
					: (mx >= lx + 6 && mx <= lx + lw - 6 && my >= ry && my <= ry + SELLER_ROW_HEIGHT - 2) ? CARD_HOVER
					: CARD;
				g.method_25294(lx + 6, ry, lx + lw - 6, ry + SELLER_ROW_HEIGHT - 2, rowBg);
				sellerRows.add(new RowBounds(e.ownerId(), lx + 6, ry, lx + lw - 6, ry + SELLER_ROW_HEIGHT - 2));

				LokaPlayerProfile p = marketService.cachedProfile(e.ownerId());
				drawSmallAvatar(g, lx + 10, ry + 5, p, e);

				String name  = p != null ? p.displayName() : e.displayName();
				String rank  = (p != null && !p.rank().isBlank()) ? p.rank() : "Rank ?";
				String town  = (p != null && !p.townName().isBlank()) ? "Town: " + p.townName() : "Town: unknown";
				int tx = lx + 46;
				g.method_51439(field_22793, class_2561.method_43470((i + 1) + ". " + fitText(name, 20)), tx, ry + 5,  WHITE, false);
				g.method_51439(field_22793, class_2561.method_43470(rank),                              tx, ry + 16, SOFT,  false);
				g.method_51439(field_22793, class_2561.method_43470(town),                              tx, ry + 27, MUTED, false);

				String vStr = MarketSnapshot.shards(netAfterTax(e.currentValue()));
				int    vw   = field_22793.method_1727(vStr);
				g.method_51439(field_22793, class_2561.method_43470(vStr), lx + lw - 14 - vw, ry + 10, GREEN, false);
				String lStr = e.activeListings() + " listings";
				int    lsw  = field_22793.method_1727(lStr);
				g.method_51439(field_22793, class_2561.method_43470(lStr), lx + lw - 14 - lsw, ry + 24, MUTED, false);

				ry += SELLER_ROW_HEIGHT;
			}
		}

		// Detail panel
		int dx = field_22789 - 274, dy = ly, dw = 246;
		g.method_25294(dx, dy, dx + dw, dy + lh, PANEL);
		if (selectedSellerId != null) drawSellerDetail(g, dx, dy, selectedSellerId);
		if (selectedSellerId != null && field_22787 != null) {
			marketService.requestPlayerProfile(selectedSellerId, field_22787);
			marketService.requestRecentSales(field_22787);
		}
	}

	private void drawSmallAvatar(class_332 g, int x, int y, LokaPlayerProfile p, PlayerMarketEntry e) {
		g.method_25294(x, y, x + 32, y + 32, 0xFF324C66);
		class_8685 skin = resolveSkin(p, e);
		if (skin != null) { class_7532.method_52722(g, skin, x + 2, y + 2, 28); return; }
		String fb = p != null ? p.displayName() : e != null ? e.displayName() : "?";
		String init = fb.isBlank() ? "?" : fb.substring(0, Math.min(2, fb.length())).toUpperCase();
		g.method_27534(field_22793, class_2561.method_43470(init), x + 16, y + 12, GOLD);
	}

	private void drawSellerDetail(class_332 g, int x, int y, String sellerId) {
		LokaPlayerProfile p  = marketService.cachedProfile(sellerId);
		PlayerMarketEntry e  = findSellerEntry(sellerId);
		RecentSaleEntry   rs = marketService.recentSale(sellerId);

		drawSellerAvatar(g, x + 16, y + 44, p, e);

		String name = p != null ? p.displayName() : e != null ? e.displayName() : "Loading player...";
		g.method_51439(field_22793, class_2561.method_43470(fitText(name, 18)), x + 92, y + 52, WHITE, false);
		String rank = (p != null && !p.rank().isBlank()) ? p.rank() : "Rank unknown";
		g.method_51439(field_22793, class_2561.method_43470(rank), x + 92, y + 66, SOFT, false);
		String town = (p != null && !p.townName().isBlank()) ? p.townName() : "Town hidden / unavailable";
		g.method_51439(field_22793, class_2561.method_43470("Town: " + fitText(town, 20)), x + 16, y + 122, WHITE, false);
		if (p != null && !p.uuid().isBlank())
			g.method_51439(field_22793, class_2561.method_43470(shorten(p.uuid(), 24)), x + 16, y + 136, MUTED, false);

		if (e != null) {
			int sy = y + 160;
			g.method_51439(field_22793, class_2561.method_43470("Listed value"),                      x + 16, sy, GOLD,  false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470(MarketSnapshot.shards(e.currentValue())), x + 16, sy, WHITE, false); sy += 14;
			g.method_51439(field_22793, class_2561.method_43470("Est. tax (5%)"),                     x + 16, sy, SOFT,  false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470(MarketSnapshot.shards(estimatedTax(e.currentValue()))), x + 16, sy, MUTED, false); sy += 14;
			g.method_51439(field_22793, class_2561.method_43470("Net after tax"),                     x + 16, sy, GREEN, false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470(MarketSnapshot.shards(netAfterTax(e.currentValue()))), x + 16, sy, WHITE, false); sy += 18;
			g.method_51439(field_22793, class_2561.method_43470("Top listing"),                       x + 16, sy, SOFT,  false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470(fitText(e.topItemName(), 22)),        x + 16, sy, WHITE, false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470("Value: " + MarketSnapshot.shards(e.topItemValue())), x + 16, sy, MUTED, false);
		}

		if (rs != null) {
			int sy = y + 320;
			g.method_51439(field_22793, class_2561.method_43470("Recent best sale sample"),         x + 16, sy, GREEN, false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470(fitText(rs.itemName(), 22)),        x + 16, sy, WHITE, false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470("Gross: " + MarketSnapshot.shards(rs.price())), x + 16, sy, SOFT, false); sy += 12;
			g.method_51439(field_22793, class_2561.method_43470("After tax: " + MarketSnapshot.shards(netAfterTax(rs.price()))), x + 16, sy, MUTED, false);
		} else {
			g.method_51439(field_22793, class_2561.method_43470("Recent sale sample unavailable yet"), x + 16, y + 320, MUTED, false);
		}
	}

	private PlayerMarketEntry findSellerEntry(String id) {
		for (PlayerMarketEntry e : marketService.sellerLeaderboard(40))
			if (e.ownerId().equals(id)) return e;
		return null;
	}

	private void drawSellerAvatar(class_332 g, int x, int y, LokaPlayerProfile p, PlayerMarketEntry e) {
		g.method_25294(x, y, x + 62, y + 62, 0xFF324C66);
		class_8685 skin = resolveSkin(p, e);
		if (skin != null) { class_7532.method_52722(g, skin, x + 7, y + 7, 48); return; }
		String fb   = p != null ? p.displayName() : e != null ? e.displayName() : "?";
		String init = fb.isBlank() ? "?" : fb.substring(0, Math.min(2, fb.length())).toUpperCase();
		g.method_27534(field_22793, class_2561.method_43470(init),     x + 31, y + 24, GOLD);
		g.method_27534(field_22793, class_2561.method_43470("loading"), x + 31, y + 38, SOFT);
	}

	private class_8685 resolveSkin(LokaPlayerProfile p, PlayerMarketEntry e) {
		if (field_22787 == null || p == null || p.uuid().isBlank()) return null;
		UUID uuid = parseUuid(p.uuid());
		if (uuid == null) return null;
		String name = !p.displayName().isBlank() ? p.displayName() : e != null ? e.displayName() : uuid.toString();
		CompletableFuture<Optional<class_8685>> f = skinCache.computeIfAbsent(uuid,
			ig -> field_22787.method_1582().method_52863(new GameProfile(uuid, name)));
		if (!f.isDone() || f.isCompletedExceptionally()) return null;
		return f.getNow(Optional.empty()).orElse(null);
	}

	// ──────── NETWORTH LOOKUP ────────
	private void renderNetworth(class_332 g) {
		int cx = field_22789 / 2;
		int y  = 114;
		g.method_25294(28, y, field_22789 - 28, field_22790 - 28, PANEL);
		g.method_27534(field_22793, class_2561.method_43470("Player Networth Lookup"), cx, y + 18, GOLD);
		g.method_27534(field_22793, class_2561.method_43470("Look up any player's current market listings and potential earnings"), cx, y + 32, SOFT);
		g.method_51439(field_22793, class_2561.method_43470("Player name:"), cx - 120, 148, SOFT, false);
		g.method_27534(field_22793, class_2561.method_43470("Press Enter or click Search"), cx, 188, MUTED);

		if (networthSearching) {
			g.method_27534(field_22793, class_2561.method_43470("Fetching from Loka API..."), cx, 220, SOFT);
			return;
		}
		if (networthError != null)
			g.method_27534(field_22793, class_2561.method_43470("Error: " + networthError), cx, 220, RED);

		if (networthResult != null) {
			int ry = 230, cardW = 380, cardH = 240;
			int cardX = cx - cardW / 2;
			g.method_25294(cardX, ry, cardX + cardW, ry + cardH, CARD);
			g.method_25294(cardX, ry, cardX + cardW, ry + 4, GREEN);
			g.method_51439(field_22793, class_2561.method_43470(networthPlayerName.isBlank() ? networthQuery : networthPlayerName), cardX + 16, ry + 14, WHITE, false);
			if (!networthRank.isBlank())
				g.method_51439(field_22793, class_2561.method_43470("Rank: " + networthRank), cardX + 16, ry + 27, SOFT, false);
			if (!networthTown.isBlank())
				g.method_51439(field_22793, class_2561.method_43470("Town: " + networthTown), cardX + 16, ry + 40, MUTED, false);
			g.method_51738(cardX + 8, cardX + cardW - 8, ry + 58, 0xFF31485E);
			String[] lines = networthResult.split("\n");
			int ly = ry + 66;
			for (String line : lines) {
				if (line.isBlank()) { ly += 5; continue; }
				boolean isHeader = line.startsWith(">");
				int col = isHeader ? GOLD : line.startsWith("  ") ? MUTED : WHITE;
				g.method_51439(field_22793, class_2561.method_43470(line.trim()), cardX + 16, ly, col, false);
				ly += 12;
			}
		} else if (!networthSearching && networthError == null && !networthQuery.isBlank()) {
			g.method_27534(field_22793, class_2561.method_43470("No data found for \"" + networthQuery + "\""), cx, 230, MUTED);
		} else if (networthQuery.isBlank()) {
			int cardW = 360, cardX = cx - 180;
			g.method_25294(cardX, 220, cardX + cardW, 340, CARD);
			g.method_25294(cardX, 220, cardX + cardW, 224, BLUE);
			g.method_51439(field_22793, class_2561.method_43470("How it works"),    cardX + 14, 234, GOLD, false);
			g.method_51439(field_22793, class_2561.method_43470("Type a player's IGN above and click Search."),   cardX + 14, 250, SOFT, false);
			g.method_51439(field_22793, class_2561.method_43470("The mod queries the Loka API for all active"),   cardX + 14, 263, SOFT, false);
			g.method_51439(field_22793, class_2561.method_43470("market listings and calculates gross earnings,"), cardX + 14, 276, SOFT, false);
			g.method_51439(field_22793, class_2561.method_43470("5% market tax, and net revenue."),               cardX + 14, 289, SOFT, false);
			g.method_51439(field_22793, class_2561.method_43470("Past completed sales are also shown."),          cardX + 14, 305, MUTED, false);
		}
	}

	private void startNetworthSearch() {
		if (networthSearchBox == null) return;
		String q = networthSearchBox.method_1882().trim();
		if (q.isBlank()) return;
		networthQuery      = q;
		networthResult     = null;
		networthError      = null;
		networthPlayerName = "";
		networthTown       = "";
		networthRank       = "";
		networthSearching  = true;
		marketService.lookupPlayerNetworth(q, field_22787, (pName, rank, town, gross, tax, net, salesText, err) -> {
			networthSearching = false;
			if (err != null) {
				networthError  = err;
			} else {
				networthPlayerName = pName;
				networthRank       = rank;
				networthTown       = town;
				StringBuilder sb = new StringBuilder();
				sb.append("> Active Listings\n");
				sb.append("  Gross value:   ").append(MarketSnapshot.shards(gross)).append("\n");
				sb.append("  Est. tax (5%): ").append(MarketSnapshot.shards(tax)).append("\n");
				sb.append("  Net revenue:   ").append(MarketSnapshot.shards(net)).append("\n");
				if (salesText != null && !salesText.isBlank()) {
					sb.append("\n> Recent Completed Sales\n").append(salesText);
				}
				networthResult = sb.toString();
			}
		});
	}

	// ──────── GRAPH DRAWING ────────
	private void drawGraphSelector(class_332 g, int x, int y, int w, String selType, MarketSnapshot snap, List<String> vis) {
		g.method_25294(x, y, x + w, y + 286, PANEL);
		g.method_51439(field_22793, class_2561.method_43470("Graph Items"), x + 14, y + 14, GOLD, false);
		int maxScroll = Math.max(0, vis.size() - GRAPH_SELECTOR_ROWS);
		graphScroll = clamp(graphScroll, 0, maxScroll);
		if (maxScroll > 0) g.method_51439(field_22793, class_2561.method_43470("Scroll"), x + w - 46, y + 14, MUTED, false);
		int ly = y + 40;
		for (int i = 0; i < GRAPH_SELECTOR_ROWS && graphScroll + i < vis.size(); i++) {
			String type = vis.get(graphScroll + i);
			ItemMarketStats stat = snap.stats().get(type);
			if (stat == null) continue;
			boolean sel = type.equals(selType);
			g.method_25294(x + 10, ly - 4, x + w - 10, ly + 16, sel ? CARD_SELECTED : CARD);
			String price = MarketSnapshot.shards(stat.lowestSale());
			int pw = field_22793.method_1727(price);
			int mc = Math.max(10, (w - 42 - pw) / 7);
			g.method_51439(field_22793, class_2561.method_43470((graphScroll + i + 1) + ". " + fitText(stat.displayName(), mc)), x + 16, ly, WHITE, false);
			g.method_51439(field_22793, class_2561.method_43470(price), x + w - 16 - pw, ly, GOLD, false);
			ly += 22;
		}
	}

	private void drawGraphPanel(class_332 g, int x, int y, int w, int h, ItemMarketStats sel, List<PricePoint> hist, float prog) {
		g.method_25294(x, y, x + w, y + h, PANEL);
		g.method_51439(field_22793, class_2561.method_43470(sel.displayName() + " | Price history"), x + 14, y + 14, GOLD, false);
		String lbl = marketService.hasRemoteHistory(sel.type())
			? "Blue = completed sale history over " + activeRange.label + " | Gold = current floor | Teal = average"
			: "Blue = saved price history over "    + activeRange.label + " | Gold = current floor | Teal = average";
		g.method_51439(field_22793, class_2561.method_43470(lbl), x + 14, y + 28, SOFT, false);

		int cl = x + 14, ct = y + 46, cr = x + w - 14, cb = y + h - 22;
		g.method_25294(cl, ct, cr, cb, 0xFF142231);
		for (int i = 1; i <= 4; i++) { int gy = ct + ((cb - ct) * i / 5); g.method_51738(cl, cr, gy, 0xFF31485E); }

		double ask = Math.max(0, sel.lowestSale()), avg = averagePrice(hist);
		double mn = ask > 0 ? ask : Double.MAX_VALUE, mx = ask > 0 ? ask : Double.MIN_VALUE;
		for (PricePoint p : hist) { if (p.lowestSale() > 0) { mn = Math.min(mn, p.lowestSale()); mx = Math.max(mx, p.lowestSale()); } }
		if (mn == Double.MAX_VALUE) { mn = 0; mx = Math.max(1, ask); }
		if (mx - mn < 1) { mx += 0.5; mn = Math.max(0, mn - 0.5); }

		if (avg > 0) {
			int ay = scale(avg, mn, mx, ct + 6, cb - 6);
			g.method_51738(cl + 4, cr - 4, ay, AVERAGE);
			g.method_51439(field_22793, class_2561.method_43470("Average: " + MarketSnapshot.shards(avg)), cl + 10, ay - 10, AVERAGE, false);
		}
		if (ask > 0) {
			int aky = scale(ask, mn, mx, ct + 6, cb - 6);
			g.method_51738(cl + 4, cr - 4, aky, ASK);
			g.method_51439(field_22793, class_2561.method_43470("Current floor: " + MarketSnapshot.shards(ask)), cl + 10, aky - 10, ASK, false);
		}

		if (hist.size() < 2) {
			g.method_51439(field_22793, class_2561.method_43470("Not enough snapshots yet for a full " + activeRange.label + " trend."), cl + 12, ct + 12, WHITE, false);
			g.method_51439(field_22793, class_2561.method_43470("Keep auto-refresh on and this chart will build over time."), cl + 12, ct + 26, SOFT, false);
		} else {
			drawAnimatedSeries(g, hist, cl + 4, ct + 6, cr - 4, cb - 6, mn, mx, PricePoint::lowestSale, BLUE, prog);
		}

		g.method_51439(field_22793, class_2561.method_43470(MarketSnapshot.shards(mx)), cr - 90, ct + 4,    WHITE, false);
		g.method_51439(field_22793, class_2561.method_43470(MarketSnapshot.shards(mn)), cr - 90, cb - 10,   WHITE, false);
		String s = hist.isEmpty() ? activeRange.label + " window" : TIME_FORMAT.format(Instant.ofEpochMilli(hist.get(0).timestamp()));
		String e = hist.isEmpty() ? "now" : TIME_FORMAT.format(Instant.ofEpochMilli(hist.get(hist.size() - 1).timestamp()));
		g.method_51439(field_22793, class_2561.method_43470(s), cl,                          cb + 4, SOFT, false);
		g.method_51439(field_22793, class_2561.method_43470(e), cr - field_22793.method_1727(e), cb + 4, SOFT, false);
	}

	private void drawAnimatedSeries(class_332 g, List<PricePoint> hist,
	                                 int l, int t, int r, int b,
	                                 double mn, double mx,
	                                 ToDoubleFunction<PricePoint> ex, int color, float prog) {
		int uw = Math.max(1, r - l), cnt = hist.size();
		int drawCnt = Math.min(cnt, Math.max(2, (int) Math.ceil(cnt * prog)));
		int px = Integer.MIN_VALUE, py = Integer.MIN_VALUE;
		for (int i = 0; i < drawCnt; i++) {
			double v = ex.applyAsDouble(hist.get(i));
			if (v <= 0) continue;
			int x = l + (uw * i / Math.max(1, cnt - 1));
			int y = scale(v, mn, mx, t, b);
			if (px != Integer.MIN_VALUE) drawLine(g, px, py, x, y, color);
			g.method_25294(x - 2, y - 2, x + 3, y + 3, color);
			px = x; py = y;
		}
	}

	private void drawLine(class_332 g, int x1, int y1, int x2, int y2, int c) {
		int dx = Math.abs(x2 - x1), sx = x1 < x2 ? 1 : -1;
		int dy = -Math.abs(y2 - y1), sy = y1 < y2 ? 1 : -1;
		int err = dx + dy;
		while (true) {
			g.method_25294(x1, y1, x1 + 2, y1 + 2, c);
			if (x1 == x2 && y1 == y2) break;
			int d2 = 2 * err;
			if (d2 >= dy) { err += dy; x1 += sx; }
			if (d2 <= dx) { err += dx; y1 += sy; }
		}
	}

	private void drawGraphCards(class_332 g, int x, int y, int w, ItemMarketStats stat, List<PricePoint> hist) {
		int cw = Math.max(100, (w - 24) / 4);
		drawCard(g, x,                  y, cw, "Current Floor", MarketSnapshot.shards(stat.lowestSale()),    ASK);
		drawCard(g, x + cw + 8,          y, cw, "Average",       MarketSnapshot.shards(averagePrice(hist)),  AVERAGE);
		drawCard(g, x + (cw + 8) * 2,    y, cw, "Range",         activeRange.label,                          BLUE);
		drawCard(g, x + (cw + 8) * 3,    y, cw, "Biggest Jump",  MarketSnapshot.shards(biggestJump(hist)),   JUMP);
	}

	private void drawCard(class_332 g, int x, int y, int w, String label, String value, int accent) {
		g.method_25294(x, y, x + w, y + 58, CARD);
		g.method_25294(x, y, x + w, y + 4, accent);
		g.method_51439(field_22793, class_2561.method_43470(label), x + 12, y + 14, SOFT, false);
		g.method_51439(field_22793, class_2561.method_43470(value), x + 12, y + 32, WHITE, false);
	}

	private void drawLeaderboard(class_332 g, int x, int y, int w, String title, List<ItemMarketStats> entries, DetailFormatter fmt, String empty) {
		g.method_25294(x, y, x + w, y + 232, PANEL);
		g.method_51439(field_22793, class_2561.method_43470(title), x + 14, y + 14, GOLD, false);
		if (entries.isEmpty()) { g.method_51439(field_22793, class_2561.method_43470(empty), x + 14, y + 42, WHITE, false); return; }
		int ly = y + 42, rank = 1;
		for (ItemMarketStats s : entries) {
			g.method_25294(x + 10, ly - 4, x + w - 10, ly + 24, CARD);
			g.method_51439(field_22793, class_2561.method_43470(rank + ". " + fitText(s.displayName(), 24)), x + 18, ly, WHITE, false);
			g.method_51439(field_22793, class_2561.method_43470(fmt.format(s)), x + 28, ly + 13, SOFT, false);
			ly += 32; rank++;
		}
	}

	// ──────── Helpers ────────
	private void rebuildState() {
		MarketSnapshot snap = marketService.snapshot();
		if (snap == null) { graphItems = List.of(); return; }
		graphItems = snap.stats().values().stream()
			.sorted(Comparator.comparing(ItemMarketStats::displayName, String.CASE_INSENSITIVE_ORDER))
			.map(ItemMarketStats::type).toList();
		if (selectedType == null && !graphItems.isEmpty()) selectedType = graphItems.get(0);
	}

	@Override
	public boolean method_25402(class_11909 ev, boolean dc) {
		double mx = ev.comp_4798(), my = ev.comp_4799();
		if (activeTab == Tab.SELLERS) {
			for (RowBounds r : sellerRows) {
				if (r.contains(mx, my)) {
					selectedSellerId = r.ownerId;
					if (field_22787 != null) {
						marketService.requestPlayerProfile(r.ownerId, field_22787);
						marketService.requestRecentSales(field_22787);
					}
					return true;
				}
			}
		}
		if (activeTab == Tab.GRAPHS) {
			List<String> vis = filteredGraphItems();
			int x = field_22789 - 260, y = 154;
			for (int i = 0; i < GRAPH_SELECTOR_ROWS && graphScroll + i < vis.size(); i++) {
				double t = y + i * 22;
				if (mx >= x + 10 && mx <= x + 212 && my >= t - 4 && my <= t + 16) {
					selectedType = vis.get(graphScroll + i); return true;
				}
			}
			// Range pill click
			int px = 28, ry = 380;
			for (GraphRange r : GraphRange.values()) {
				int w = field_22793.method_1727(r.label) + 12;
				if (mx >= px && mx <= px + w && my >= ry && my <= ry + 14) {
					activeRange = r;
					LokaMarketSettings.get().graphRange = r.key;
					LokaMarketSettings.save();
					return true;
				}
				px += w + 4;
			}
		}
		return super.method_25402(ev, dc);
	}

	@Override
	public boolean method_25401(double mx, double my, double ha, double va) {
		if (activeTab == Tab.SELLERS && mx >= 28 && mx <= field_22789 - 306 && my >= 114 && my <= field_22790 - 44) {
			List<PlayerMarketEntry> sellers = marketService.sellerLeaderboard(40);
			int vis = Math.max(1, (field_22790 - 114 - 48) / SELLER_ROW_HEIGHT);
			sellerScroll = clamp(sellerScroll - (int) Math.signum(va), 0, Math.max(0, sellers.size() - vis));
			return true;
		}
		if (activeTab == Tab.GRAPHS && mx >= field_22789 - 260 && mx <= field_22789 - 38 && my >= 114 && my <= 400) {
			graphScroll = clamp(graphScroll - (int) Math.signum(va), 0, Math.max(0, filteredGraphItems().size() - GRAPH_SELECTOR_ROWS));
			return true;
		}
		return super.method_25401(mx, my, ha, va);
	}

	@Override
	public boolean method_25404(int key, int sc, int mod) {
		if (activeTab == Tab.NETWORTH && networthSearchBox != null && networthSearchBox.method_1878()) {
			if (key == 257 || key == 335) { startNetworthSearch(); return true; }
		}
		return super.method_25404(key, sc, mod);
	}

	private List<String> filteredGraphItems() {
		MarketSnapshot snap = marketService.snapshot();
		if (snap == null) return List.of();
		String q = searchBox == null ? "" : searchBox.method_1882().trim().toLowerCase();
		if (q.isBlank()) return graphItems;
		return graphItems.stream().filter(type -> {
			ItemMarketStats s = snap.stats().get(type);
			return s != null && (s.displayName().toLowerCase().contains(q) || s.type().toLowerCase().contains(q));
		}).toList();
	}

	private List<PricePoint> filterHistory(List<PricePoint> hist) {
		if (hist.isEmpty() || activeRange.duration == null) return hist;
		long cut = Instant.now().minus(activeRange.duration).toEpochMilli();
		List<PricePoint> f = hist.stream().filter(p -> p.timestamp() >= cut).toList();
		return f.isEmpty() ? hist : f;
	}

	private static void openExternalLink() {
		try {
			URI uri = URI.create(STROMGARDE_URL);
			if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
				java.awt.Desktop.getDesktop().browse(uri); return;
			}
		} catch (Exception ignored) {}
		try { new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", STROMGARDE_URL).start(); } catch (Exception ignored) {}
	}

	private static int scale(double v, double mn, double mx, int t, int b) {
		double n = Math.max(0, Math.min(1, (v - mn) / (mx - mn)));
		return b - (int) Math.round(n * (b - t));
	}

	private static double averagePrice(List<PricePoint> h) {
		double tot = 0; int c = 0;
		for (PricePoint p : h) if (p.lowestSale() > 0) { tot += p.lowestSale(); c++; }
		return c == 0 ? 0 : tot / c;
	}

	private static double biggestJump(List<PricePoint> h) {
		double b = 0;
		for (int i = 1; i < h.size(); i++) b = Math.max(b, Math.abs(h.get(i).lowestSale() - h.get(i-1).lowestSale()));
		return b;
	}

	private static double estimatedTax(double g) { return Math.max(0, g * DEFAULT_MARKET_TAX); }
	private static double netAfterTax (double g) { return Math.max(0, g - estimatedTax(g)); }

	private String fitText(String v, int max) {
		if (v == null || v.isBlank()) return "Unknown";
		return v.length() <= max ? v : v.substring(0, Math.max(1, max - 3)) + "...";
	}

	private static int clamp(int v, int mn, int mx) { return Math.max(mn, Math.min(mx, v)); }
	private static String shorten(String v, int mx) { return v == null ? "" : v.length() <= mx ? v : v.substring(0, mx - 3) + "..."; }
	private static UUID parseUuid(String r) { try { return UUID.fromString(r); } catch (IllegalArgumentException e) { return null; } }

	@Override public boolean method_25421() { return false; }

	// ──────── Inner types ────────
	private enum Tab {
		OVERVIEW("Overview"),
		GRAPHS("Graphs"),
		SELLERS("Potential Revenue"),
		NETWORTH("Networth");
		private final String label;
		Tab(String l) { this.label = l; }
	}

	private enum GraphRange {
		ONE_DAY      ("24h", "24h",  Duration.ofDays(1)),
		SEVEN_DAYS   ("7d",  "7d",   Duration.ofDays(7)),
		FOURTEEN_DAYS("14d", "14d",  Duration.ofDays(14)),
		SIX_MONTHS   ("6mo", "6mo",  Duration.ofDays(183)),
		ONE_YEAR     ("1y",  "1y",   Duration.ofDays(365)),
		THREE_YEARS  ("3y",  "3y",   Duration.ofDays(1095)),
		FIVE_YEARS   ("5y",  "5y",   Duration.ofDays(1825)),
		ALL_TIME     ("All", "all",  null);
		private final String label, key;
		private final Duration duration;
		GraphRange(String l, String k, Duration d) { label = l; key = k; duration = d; }
		private static GraphRange fromKey(String k) {
			for (GraphRange r : values()) if (r.key.equalsIgnoreCase(k)) return r;
			return SEVEN_DAYS;
		}
	}

	private record RowBounds(String ownerId, int left, int top, int right, int bottom) {
		private boolean contains(double mx, double my) { return mx >= left && mx <= right && my >= top && my <= bottom; }
	}

	@FunctionalInterface
	private interface DetailFormatter { String format(ItemMarketStats s); }
}
