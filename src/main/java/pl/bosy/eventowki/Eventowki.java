            if (!"miecz".equals(type(held)) && !"boss".equals(type(held))) return false;
            setKills(held, n);
            s.sendMessage(Component.text("Ustawiono kille", NamedTextColor.GREEN));
            return true;
        }
        // /eventowka czas <ile> - zmienia czas przedmiotu w rece
        if (args[0].equalsIgnoreCase("czas")) {
            long ms = args.length == 2 ? parseTime(args[1]) : -1;
            if (!(s instanceof Player pl) || ms < 0) return false;
            ItemStack held = pl.getInventory().getItemInMainHand();
            if (type(held) == null) return false;
            setTime(held, ms);
            s.sendMessage(Component.text("Ustawiono czas", NamedTextColor.GREEN));
            return true;
        }
        ItemStack item = create(args[0].toLowerCase(Locale.ROOT));
        Player target = s instanceof Player pl ? pl : null;
        long ms = 0;
        if (args.length == 2) {
            long parsed = parseTime(args[1]);
            if (parsed >= 0) ms = parsed;
            else target = getServer().getPlayerExact(args[1]);
        } else if (args.length == 3) {
            target = getServer().getPlayerExact(args[1]);
            ms = parseTime(args[2]);
        }
        if (target == null || item == null || ms < 0) return false;
        setTime(item, ms);
        setKills(item, Math.max(kills, 0));
        target.getInventory().addItem(item).values()
                .forEach(left -> target.getWorld().dropItem(target.getLocation(), left));
        s.sendMessage(Component.text("Dano eventówkę graczowi " + target.getName(), NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        return args.length == 1 ? List.of("boss", "tworca", "sakura", "rog", "miecz", "czas", "kille") : null;
    }
}
