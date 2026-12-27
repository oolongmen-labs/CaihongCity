package com.caihongcity.portal.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.StringArgumentType;

/**
 * 「把这一行剩下的话整段收下」的参数类型。
 *
 * <p>原版 {@code StringArgumentType.word()/string()/greedyString()} 都只认
 * {@code [0-9A-Za-z_-+.]+}，中文名必须加引号才解析得动（{@code /account reset "空降玩家"}）。
 * 管理员要做的事是「照着玩家名敲一遍」，加引号既反直觉又容易漏，所以这里自己读剩余字符：
 * 不做任何字符白名单，遇到行尾才停，前后空白裁掉。</p>
 */
public final class RestOfLineArgument implements ArgumentType<String> {

    public static RestOfLineArgument restOfLine() {
        return new RestOfLineArgument();
    }

    public static String get(String name, CommandContext<?> context) {
        return StringArgumentType.getString(context, name);
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        final StringBuilder sb = new StringBuilder();
        while (reader.canRead()) {
            sb.append(reader.read());
        }
        return sb.toString().trim();
    }
}
