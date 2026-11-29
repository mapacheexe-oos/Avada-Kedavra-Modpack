package mx.arcadia.whitelist;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.StoredUserEntry;
import net.minecraft.server.players.UserWhiteList;
import net.minecraft.server.players.UserWhiteListEntry;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Collectors;

@Mod("arcadiawhitelist")
public final class ArcadiaWhitelist {
    public ArcadiaWhitelist() { MinecraftForge.EVENT_BUS.addListener(this::register); }
    private void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcadiawl")
            .requires(s -> s.hasPermission(4) && s.getEntity() == null)
            .then(Commands.literal("list").executes(c -> list(c.getSource())))
            .then(Commands.literal("add").then(Commands.argument("name", StringArgumentType.word())
                .executes(c -> change(c.getSource(), StringArgumentType.getString(c,"name"), true))))
            .then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word())
                .executes(c -> change(c.getSource(), StringArgumentType.getString(c,"name"), false)))));
    }
    private static UUID offline(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(StandardCharsets.UTF_8));
    }
    private static UserWhiteList whitelist(CommandSourceStack source) {
        return source.getServer().getPlayerList().getWhiteList();
    }
    // StoredUserEntry#getUser is package-private in 1.20.1; locate its single erased user field.
    private static GameProfile profile(UserWhiteListEntry entry) {
        try {
            for (Field f : StoredUserEntry.class.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Object.class) {
                    f.setAccessible(true);
                    return (GameProfile)f.get(entry);
                }
            }
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        throw new IllegalStateException("Cannot read whitelist profile");
    }
    private static int list(CommandSourceStack source) {
        String result = whitelist(source).getEntries().stream().map(ArcadiaWhitelist::profile)
            .filter(p -> p != null && p.getName() != null)
            .map(p -> p.getName()+"="+p.getId()).sorted().collect(Collectors.joining(","));
        source.sendSuccess(() -> Component.literal("ARCADIAWL1:"+result),false);
        return 1;
    }
    private static int change(CommandSourceStack source, String name, boolean add) {
        if (!name.matches("[A-Za-z0-9_]{3,16}") || source.getServer().usesAuthentication()) {
            source.sendFailure(Component.literal("ARCADIAWL_ERROR: invalid name or online mode"));
            return 0;
        }
        UserWhiteList wl = whitelist(source);
        GameProfile target = new GameProfile(offline(name),name);
        boolean exact = false;
        for (UserWhiteListEntry entry : new ArrayList<>(wl.getEntries())) {
            GameProfile old = profile(entry);
            if (old == null || old.getName() == null || !old.getName().equalsIgnoreCase(name)) continue;
            if (add && old.getId().equals(target.getId()) && old.getName().equals(name)) { exact = true; continue; }
            wl.remove(old);
        }
        if (add && !exact) wl.add(new UserWhiteListEntry(target));
        if (add && !wl.isWhiteListed(target)) {
            source.sendFailure(Component.literal("ARCADIAWL_ERROR: verification failed"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("ARCADIAWL_OK:"+name+"="+target.getId()),false);
        return 1;
    }
}
