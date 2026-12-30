#!/usr/bin/env bash
# Temporary helper: prints the API of the Minecraft classes the mods talk to,
# so the code can be written against the exact game version.
set -u
CP=$(./gradlew -q printClientClasspath | grep '^CLIENT_CP=' | sed 's/^CLIENT_CP=//')
while IFS='|' read -r flags c p; do
  [ -z "$c" ] && continue
  echo "@@@@ $c"
  if [ -n "$p" ]; then javap -cp "$CP" $flags "$c" 2>&1 | grep -E "$p"; else javap -cp "$CP" $flags "$c" 2>&1; fi
done < ci/probe.txt
# The packets a client can send while it plays.
echo "@@@@ packets from the client"
echo "$CP" | tr ':' '\n' | while read -r jar; do
  case "$jar" in *.jar) ;; *) continue ;; esac
  unzip -l "$jar" 2>/dev/null | awk '{print $4}' | grep -E "network/protocol/(game|common|cookie|ping)/Serverbound[A-Za-z]*\.class" | sed 's#.*/protocol/##; s#\.class##'
done | sort -u
# Who asks for the server thread, and how.
echo "@@@@ handlers and the server thread"
javap -cp "$CP" -p -c net.minecraft.server.network.ServerGamePacketListenerImpl 2>&1 | grep -E "^  public void handle|ensureRunningOnSameThread|tryHandleChat|performUnsignedChatCommand|performSignedChatCommand" | cut -c1-260
javap -cp "$CP" -p -c net.minecraft.server.network.ServerCommonPacketListenerImpl 2>&1 | grep -E "^  public void handle|ensureRunningOnSameThread" | cut -c1-260
javap -cp "$CP" -p -c net.minecraft.network.protocol.PacketUtils 2>&1 | grep -E "^  [a-z]|invoke|athrow|getstatic" | cut -c1-260
echo "$CP" | tr ':' '\n' | sed 's#.*/##' | grep -i 'fabric' | sort | head -80
# The order in which a picture's corners are given.
echo "@@@@ blit"
javap -cp "$CP" -p -l -c net.minecraft.client.gui.GuiGraphicsExtractor 2>&1 | awk '/void blit\(net.minecraft.resources.Identifier, int, int, int, int, float, float, float, float\)/{on=1} on{print} on&&/^$/{exit}' | cut -c1-200 | head -70
javap -cp "$CP" -p -l -c net.minecraft.client.gui.GuiGraphicsExtractor 2>&1 | grep -E "^  (public|private) void (blit|innerBlit|submitBlit)" | cut -c1-260
exit 0
