package com.dynacrown.dynalaptop.ui;

import java.util.HashMap;
import java.util.Map;

/** The laptop's little pictures, twelve dots a side, drawn dot by dot so that no picture file is needed. */
final class Icons {
	private static final Map<String, String[]> ALL = new HashMap<>();
	private static final int[] INK = new int[128];

	static {
		INK['k'] = 0xFF1C1C24;
		INK['w'] = 0xFFFFFFFF;
		INK['y'] = 0xFFFFD257;
		INK['o'] = 0xFFE0951E;
		INK['b'] = 0xFF3B6FD9;
		INK['g'] = 0xFF3FAE52;
		INK['r'] = 0xFFE0453F;
		INK['p'] = 0xFF9A55D6;
		INK['c'] = 0xFF7CCBEA;
		INK['s'] = 0xFFB9BCC8;
		INK['d'] = 0xFF4A4D5C;
		INK['n'] = 0xFF7A5230;
		ALL.put("files", new String[] {"............", ".oooo.......", "oyyyyooooooo", "oyyyyyyyyyyo", "oooooooooooo", "oyyyyyyyyyyo", "oyyyyyyyyyyo", "oyyyyyyyyyyo", "oyyyyyyyyyyo", "oyyyyyyyyyyo", "oooooooooooo", "............"});
		ALL.put("notes", new String[] {"..dddddddd..", ".dwwwwwwwwd.", ".dwkkkkkkwd.", ".dwwwwwwwwd.", ".dwkkkkkwwd.", ".dwwwwwwwwd.", ".dwkkkkkkwd.", ".dwwwwwwwwd.", ".dwkkkkwwwd.", ".dwwwwwwwwd.", ".dyyyyyyyyd.", "..dddddddd.."});
		ALL.put("paint", new String[] {"....nnnn....", "..nnwwwwnn..", ".nwrrwwbbwn.", ".nwrrwwbbwn.", "nwwwwwwwwwwn", "nwggwwwwyywn", "nwggwwwwyywn", "nwwwwwwnnnwn", ".nwwwwn..nn.", ".nwppwn.....", "..nnnn......", "............"});
		ALL.put("mail", new String[] {"............", "............", "bbbbbbbbbbbb", "bwbwwwwwwbwb", "bwwbwwwwbwwb", "bwwwbwwbwwwb", "bwwwwbbwwwwb", "bwwwwwwwwwwb", "bwwwwwwwwwwb", "bbbbbbbbbbbb", "............", "............"});
		ALL.put("market", new String[] {"....kkkk....", "...k....k...", "...k....k...", ".gggggggggg.", ".gggggggggg.", ".ggwggggwgg.", ".gggggggggg.", ".gggwwwwggg.", ".gggggggggg.", ".gggggggggg.", ".gggggggggg.", "............"});
		ALL.put("settings", new String[] {"....ssss....", ".ss.ssss.ss.", ".ssssssssss.", "..ssssssss..", "ssss.dd.ssss", "sss.d..d.sss", "sss.d..d.sss", "ssss.dd.ssss", "..ssssssss..", ".ssssssssss.", ".ss.ssss.ss.", "....ssss...."});
		ALL.put("calc", new String[] {".dddddddddd.", ".dccccccccd.", ".dccccccccd.", ".dddddddddd.", ".dwwdwwdood.", ".dwwdwwdood.", ".dddddddddd.", ".dwwdwwdood.", ".dwwdwwdood.", ".dddddddddd.", ".dwwdwwdrrd.", ".dddddddddd."});
		ALL.put("snake", new String[] {"............", "..gggggg....", ".gkggggg....", ".ggggggg....", "....gggg....", "....gggggggg", "....gggggggg", ".........ggg", ".gggggggggg.", ".ggggggggg..", "..........r.", "............"});
		ALL.put("note", new String[] {".ssssssss...", ".swwwwwwss..", ".swkkkkwwss.", ".swwwwwwwws.", ".swkkkkkkws.", ".swwwwwwwws.", ".swkkkkkkws.", ".swwwwwwwws.", ".swkkkkwwws.", ".swwwwwwwws.", ".ssssssssss.", "............"});
		ALL.put("picture", new String[] {"............", "nnnnnnnnnnnn", "nccccccccyyn", "nccccccccyyn", "nccccgcccccn", "ncccgggccccn", "nccgggggcgcn", "ncggggggggcn", "nggggggggggn", "nggggggggggn", "nnnnnnnnnnnn", "............"});
		ALL.put("crown", new String[] {"............", "............", "y....yy....y", "yy..yyyy..yy", "yyy.yyyy.yyy", "yyyyyyyyyyyy", "yyyyyyyyyyyy", "yoyyoyyoyyoy", "yyyyyyyyyyyy", "oooooooooooo", "............", "............"});
		ALL.put("browser", new String[] {"....bbbb....", "..bbcbbcbb..", ".bccbccbccb.", ".bcbbccbbcb.", "bbbbbbbbbbbb", "bccbccccbccb", "bccbccccbccb", "bbbbbbbbbbbb", ".bcbbccbbcb.", ".bccbccbccb.", "..bbcbbcbb..", "....bbbb...."});
		ALL.put("net", new String[] {"............", "..bbbbbbbb..", ".bb......bb.", "bb..bbbb..bb", "...bb..bb...", "..bb....bb..", ".....bb.....", "....bbbb....", ".....bb.....", "............", ".....bb.....", ".....bb....."});
		ALL.put("trails", new String[] {"kkkkkkkkkkkk", "kbbbbbb....k", "k.....b....k", "k.....b.rr.k", "k.....b.r..k", "k..gggb.r..k", "k..g....r..k", "k..g.rrrr..k", "k..g.......k", "k..gggggy..k", "k..........k", "kkkkkkkkkkkk"});
		ALL.put("cloud", new String[] {"............", "............", "....ccc.....", "...ccccc.cc.", "..cccccccccc", ".ccccccccccc", "cccccccccccc", "cccccccccccc", ".bbbbbbbbbb.", "............", "............", "............"});
		ALL.put("chat", new String[] {"............", ".gggggggggg.", "gggggggggggg", "ggwwwwwwwwgg", "gggggggggggg", "ggwwwwwwgggg", "gggggggggggg", ".gggggggggg.", "...ggg......", "..ggg.......", "..gg........", "............"});
		ALL.put("board", new String[] {"nnnnnnnnnnnn", "nwwwwwwwwwwn", "nwrwwwwwbwwn", "nwwrwwwbwwwn", "nwwwrwbwwwwn", "nwwwwgwwwwwn", "nwwwgwgwwwwn", "nwwgwwwgwwwn", "nwwwwwwwwwwn", "nnnnnnnnnnnn", "...n....n...", "..nn....nn.."});
		ALL.put("term", new String[] {"dddddddddddd", "dkkkkkkkkkkd", "dkgkkkkkkkkd", "dkkgkkkkkkkd", "dkkkgkkkkkkd", "dkkgkkkkkkkd", "dkgkkgggkkkd", "dkkkkkkkkkkd", "dkkkkkkkkkkd", "dkkkkkkkkkkd", "dddddddddddd", "............"});
		ALL.put("sweeper", new String[] {"gggggggggggg", "gggggggggggg", "ggkkggggkkgg", "ggkkggggkkgg", "ggggkkkkgggg", "gggkkkkkkggg", "gggkkkkkkggg", "gggkkggkkggg", "gggggggggggg", "gggggggggggg", "gggggggggggg", "gggggggggggg"});
		ALL.put("slide", new String[] {"............", ".yyyyy.ooooo", ".yyyyy.ooooo", ".yywyy.oowoo", ".yyyyy.ooooo", ".yyyyy.ooooo", "............", ".rrrrr.sssss", ".rrrrr.sssss", ".rrwrr.sssss", ".rrrrr.sssss", ".rrrrr.sssss"});
		ALL.put("lock", new String[] {"............", "....dddd....", "...d....d...", "...d....d...", "..yyyyyyyy..", "..yyyyyyyy..", "..yyykkyyy..", "..yyykkyyy..", "..yyyyyyyy..", "..yyyyyyyy..", "............", "............"});
		ALL.put("power", new String[] {".....rr.....", ".....rr.....", "..rr.rr.rr..", ".rr..rr..rr.", ".rr..rr..rr.", "rr...rr...rr", "rr........rr", "rr........rr", ".rr......rr.", ".rrr....rrr.", "..rrrrrrrr..", "....rrrr...."});
		ALL.put("tasks", new String[] {"............", "dddddddddddd", "dkkkkkkkkkkd", "dkkkkkgkkkkd", "dkkkkgkgkkkd", "dkgkkgkgkkkd", "dgkgkgkkgkgd", "dkkkgkkkkgkd", "dkkkkkkkkkkd", "dddddddddddd", "....dddd....", "...dddddd..."});
		ALL.put("home", new String[] {".....rr.....", "....rrrr....", "...rrrrrr...", "..rrrrrrrr..", ".rrrrrrrrrr.", "..wwwwwwww..", "..wwyywwww..", "..wwyywnnw..", "..wwwwwnnw..", "..wwwwwnnw..", "..wwwwwnnw..", "............"});
		ALL.put("dynafy", new String[] {"....gggg....", "..gggggggg..", ".gggggggggg.", ".ggkkkkkkgg.", "gggggggggggg", "gggkkkkkkggg", "gggggggggggg", "ggggkkkkgggg", ".gggggggggg.", ".gggggggggg.", "..gggggggg..", "....gggg...."});
		ALL.put("craft", new String[] {"....ss......", "....ss......", "...cccc.....", "...cccc.....", "..pppppp....", ".pppppppp...", ".pppwpppp...", ".pppppppp...", "..pppppp..y.", "........yyy.", ".nnnnnn..y..", "............"});
		ALL.put("stock", new String[] {"............", ".nnnnnnnnnn.", ".nooooooooon", ".nooooooooon", ".nnnnsssnnnn", ".nooosysooon", ".nooossooon.", ".nooooooooon", ".nooooooooon", ".nnnnnnnnnn.", "............", "............"});
		ALL.put("radar", new String[] {"............", "..yy........", ".yyyy.ssss..", ".yyyysssssss", "..yysssssss.", "...ssssssss.", "............", "..c..c..c...", ".c..c..c....", "............", "..c..c..c...", "............"});
		ALL.put("bank", new String[] {".....yy.....", "...yyyyyy...", ".yyyyyyyyyy.", "oooooooooooo", "..s.s..s.s..", "..s.s..s.s..", "..s.s..s.s..", "..s.s..s.s..", "..s.s..s.s..", "oooooooooooo", "oooooooooooo", "............"});
		ALL.put("news", new String[] {"............", "ssssssssss..", "swwwwwwwwsss", "swkkkkkkwsws", "swwwwwwwwsws", "swrrwkkkwsws", "swrrwwwwwsws", "swwwwkkkwsws", "swkkkkkkwsws", "swwwwwwwwsss", "ssssssssssss", "............"});
		ALL.put("skin", new String[] {"...nnnnnn...", "...nnnnnn...", "...owwoow...", "...oooooo...", "...oorroo...", "cccccccccccc", "ccccccccccco", "oocccccccoo.", "oocccccccoo.", "...bbbbbb...", "...bb..bb...", "...bb..bb..."});
		ALL.put("printer", new String[] {"............", "...wwwwww...", "...wkkkkw...", "...wwwwww...", ".ssssssssss.", ".ssssssssgs.", ".sddddddddss", ".ssssssssss.", "...wwwwww...", "...wkkkww...", "...wwwwww...", "............"});
		ALL.put("switch", new String[] {"............", "............", "............", "....dddd....", "...drrrrd...", "...drrrrd...", "....dddd....", "..dddddddd..", ".dddddddddd.", ".dddddddddd.", "............", "............"});
		ALL.put("speaker", new String[] {"..nnnnnnnn..", "..nddddddn..", "..ndkssdkn..", "..nddddddn..", "..nddddddd..", "..ndkkkkdn..", "..nkssskkn..", "..nkssskkn..", "..ndkkkkdn..", "..nddddddn..", "..nnnnnnnn..", "............"});
		ALL.put("monitor", new String[] {"dddddddddddd", "dppppppppppd", "dppppppppppd", "drrrrrrrrrrd", "dooooooyyood", "dooooooyyood", "dkkkkkkkkkkd", "dddddddddddd", ".....dd.....", ".....dd.....", "...dddddd...", "............"});
		ALL.put("usb", new String[] {"............", "........ss..", ".......ssss.", "......sswss.", ".....dssss..", "....dddss...", "...ddydd....", "..ddyddd....", "..ddddd.....", "...ddd......", "............", "............"});
	}

	private Icons() {
	}

	/** Draws the picture of that name, each dot {@code scale} pixels a side; dots of one colour side by side go as one. */
	static void draw(Surface s, String name, int x, int y, int scale) {
		String[] rows = ALL.get(name);
		if (rows == null) return;
		for (int r = 0; r < rows.length; r++) {
			String row = rows[r];
			for (int c = 0; c < row.length();) {
				char ink = row.charAt(c);
				int end = c + 1;
				while (end < row.length() && row.charAt(end) == ink) end++;
				if (ink != '.') s.fill(x + c * scale, y + r * scale, (end - c) * scale, scale, INK[ink]);
				c = end;
			}
		}
	}
}
