package team.shit.sandboxrollback;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class RollbackCommands {
    private RollbackCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("rollback")
                .then(Commands.literal("save")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> save(ctx, 0))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(8, 256))
                                        .executes(ctx -> save(ctx, IntegerArgumentType.getInteger(ctx, "radius"))))))
                .then(Commands.literal("list").executes(RollbackCommands::list))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(RollbackCommands::delete)))
                .then(Commands.literal("load")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> load(ctx, false))
                                .then(Commands.literal("force").executes(ctx -> load(ctx, true)))))
                .then(Commands.literal("time")
                        .then(Commands.argument("duration", StringArgumentType.word())
                                .executes(ctx -> time(ctx, false))
                                .then(Commands.literal("force").executes(ctx -> time(ctx, true)))))
                .then(Commands.literal("until")
                        .then(Commands.argument("clock", StringArgumentType.word())
                                .executes(ctx -> until(ctx, false))
                                .then(Commands.literal("force").executes(ctx -> until(ctx, true)))))
                .then(Commands.literal("death")
                        .executes(ctx -> death(ctx, 0, false))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                .executes(ctx -> death(ctx, IntegerArgumentType.getInteger(ctx, "seconds"), false))
                                .then(Commands.literal("force")
                                        .executes(ctx -> death(ctx, IntegerArgumentType.getInteger(ctx, "seconds"), true))))
                        .then(Commands.literal("force").executes(ctx -> death(ctx, 0, true))))
                .then(Commands.literal("preview")
                        .then(Commands.literal("time")
                                .then(Commands.argument("duration", StringArgumentType.word())
                                        .executes(RollbackCommands::previewTime)))
                        .then(Commands.literal("death")
                                .executes(ctx -> previewDeath(ctx, 0))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                        .executes(ctx -> previewDeath(ctx, IntegerArgumentType.getInteger(ctx, "seconds"))))))
                .then(Commands.literal("undo").executes(RollbackCommands::undo))
                .then(Commands.literal("status").executes(RollbackCommands::status))
                .then(Commands.literal("anchor")
                        .then(Commands.literal("here").executes(RollbackCommands::anchorHere))
                        .then(Commands.literal("clear").executes(RollbackCommands::anchorClear)))
                .then(Commands.literal("area")
                        .then(Commands.literal("clear").executes(RollbackCommands::areaClear))
                        .then(Commands.argument("x1", IntegerArgumentType.integer())
                                .then(Commands.argument("y1", IntegerArgumentType.integer())
                                        .then(Commands.argument("z1", IntegerArgumentType.integer())
                                                .then(Commands.argument("x2", IntegerArgumentType.integer())
                                                        .then(Commands.argument("y2", IntegerArgumentType.integer())
                                                                .then(Commands.argument("z2", IntegerArgumentType.integer())
                                                                        .executes(RollbackCommands::areaSet))))))))
                .then(Commands.literal("config")
                        .then(Commands.literal("reload").executes(RollbackCommands::configReload))
                        .then(Commands.argument("key", StringArgumentType.word())
                                .then(Commands.argument("value", StringArgumentType.word())
                                        .executes(RollbackCommands::configSet)))));
    }

    private static int save(CommandContext<CommandSourceStack> ctx, int radius) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        int r = radius > 0 ? radius : RollbackEngine.INSTANCE.config().defaultRadius;
        reply(ctx, RollbackEngine.INSTANCE.saveCheckpoint(
                StringArgumentType.getString(ctx, "name"), RollbackEngine.Scope.radius(player, r), player));
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        reply(ctx, RollbackEngine.INSTANCE.listCheckpoints());
        return 1;
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        reply(ctx, RollbackEngine.INSTANCE.deleteCheckpoint(StringArgumentType.getString(ctx, "name")));
        return 1;
    }

    private static int load(CommandContext<CommandSourceStack> ctx, boolean force) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        reply(ctx, RollbackEngine.INSTANCE.loadCheckpoint(
                StringArgumentType.getString(ctx, "name"), player, force));
        return 1;
    }

    private static int time(CommandContext<CommandSourceStack> ctx, boolean force) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        long seconds = parseDuration(StringArgumentType.getString(ctx, "duration"));
        if (seconds <= 0) {
            reply(ctx, "Invalid duration. Use e.g. 30s, 2m, 1h30m.");
            return 0;
        }
        reply(ctx, RollbackEngine.INSTANCE.rewindTime(
                seconds, RollbackEngine.INSTANCE.defaultScope(player), player, force));
        return 1;
    }

    private static int until(CommandContext<CommandSourceStack> ctx, boolean force) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        String clock = StringArgumentType.getString(ctx, "clock");
        LocalTime time;
        try {
            String[] parts = clock.split(":");
            if (parts.length != 2 && parts.length != 3) {
                throw new IllegalArgumentException();
            }
            time = LocalTime.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    parts.length == 3 ? Integer.parseInt(parts[2]) : 0);
        } catch (Exception e) {
            reply(ctx, "Invalid clock time. Use HH:MM:SS.");
            return 0;
        }
        long now = System.currentTimeMillis();
        long target = LocalDateTime.of(LocalDate.now(), time)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        if (target > now) {
            target -= 86400000L;
        }
        reply(ctx, RollbackEngine.INSTANCE.rewindUntil(
                target, RollbackEngine.INSTANCE.defaultScope(player), player, force));
        return 1;
    }

    private static int death(CommandContext<CommandSourceStack> ctx, int fallback, boolean force) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        int seconds = fallback > 0 ? fallback : RollbackEngine.INSTANCE.config().deathOffsetSeconds;
        reply(ctx, RollbackEngine.INSTANCE.rewindDeath(
                seconds, RollbackEngine.INSTANCE.defaultScope(player), player, force));
        return 1;
    }

    private static int previewTime(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        long seconds = parseDuration(StringArgumentType.getString(ctx, "duration"));
        reply(ctx, RollbackEngine.INSTANCE.previewTime(
                seconds, RollbackEngine.INSTANCE.defaultScope(player), player));
        return 1;
    }

    private static int previewDeath(CommandContext<CommandSourceStack> ctx, int fallback) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        int seconds = fallback > 0 ? fallback : RollbackEngine.INSTANCE.config().deathOffsetSeconds;
        reply(ctx, RollbackEngine.INSTANCE.previewDeath(
                seconds, RollbackEngine.INSTANCE.defaultScope(player), player));
        return 1;
    }

    private static int undo(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        reply(ctx, RollbackEngine.INSTANCE.undo(player));
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        reply(ctx, RollbackEngine.INSTANCE.status(player));
        return 1;
    }

    private static int anchorHere(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = requirePlayer(ctx);
        if (player == null) {
            return 0;
        }
        RollbackEngine.INSTANCE.setAnchor(
                RollbackEngine.Scope.radius(player, RollbackEngine.INSTANCE.config().defaultRadius));
        reply(ctx, "Rollback anchor pinned to your position.");
        return 1;
    }

    private static int anchorClear(CommandContext<CommandSourceStack> ctx) {
        RollbackEngine.INSTANCE.clearScope();
        reply(ctx, "Rollback anchor and area cleared.");
        return 1;
    }

    private static int areaSet(CommandContext<CommandSourceStack> ctx) {
        RollbackEngine.INSTANCE.setArea(
                IntegerArgumentType.getInteger(ctx, "x1"),
                IntegerArgumentType.getInteger(ctx, "y1"),
                IntegerArgumentType.getInteger(ctx, "z1"),
                IntegerArgumentType.getInteger(ctx, "x2"),
                IntegerArgumentType.getInteger(ctx, "y2"),
                IntegerArgumentType.getInteger(ctx, "z2"));
        reply(ctx, "Rollback area set.");
        return 1;
    }

    private static int areaClear(CommandContext<CommandSourceStack> ctx) {
        RollbackEngine.INSTANCE.clearScope();
        reply(ctx, "Rollback area cleared.");
        return 1;
    }

    private static int configSet(CommandContext<CommandSourceStack> ctx) {
        reply(ctx, RollbackEngine.INSTANCE.configSet(
                StringArgumentType.getString(ctx, "key"), StringArgumentType.getString(ctx, "value")));
        return 1;
    }

    private static int configReload(CommandContext<CommandSourceStack> ctx) {
        reply(ctx, RollbackEngine.INSTANCE.reloadConfig());
        return 1;
    }

    private static ServerPlayer requirePlayer(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            reply(ctx, "This command is for singleplayer use only.");
            return null;
        }
        return player;
    }

    private static void reply(CommandContext<CommandSourceStack> ctx, String text) {
        for (String line : text.split("\n")) {
            ctx.getSource().sendSuccess(() -> Component.literal("[Sandbox Rollback] " + line), false);
        }
    }

    public static long parseDuration(String input) {
        String value = input.toLowerCase().replace("s", "").trim();
        if (value.isEmpty()) {
            return -1;
        }
        long total = 0;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            } else if (c == 'm' || c == 'h') {
                if (digits.isEmpty()) {
                    return -1;
                }
                long n = Long.parseLong(digits.toString());
                total += c == 'h' ? n * 3600L : n * 60L;
                digits.setLength(0);
            } else {
                return -1;
            }
        }
        if (digits.isEmpty()) {
            return total;
        }
        return total + Long.parseLong(digits.toString());
    }
}
