package tv.sofa.app.core;

/** Qué lista toca según la VPN. */
public enum Slot {
    NORMAL, VPN;

    public enum Mode { AUTO, NORMAL, VPN }

    /** null: no hay lista que se pueda usar ahora. La lista «con VPN» nunca sustituye a la normal. */
    public static Slot choose(Mode mode, boolean vpnActive, boolean hasNormal, boolean hasVpn) {
        if (mode == Mode.VPN) return hasVpn ? VPN : null;
        if (mode == Mode.NORMAL) return hasNormal ? NORMAL : null;
        if (vpnActive && hasVpn) return VPN;
        return hasNormal ? NORMAL : null;
    }

    /** En automático, la lista «con VPN» solo se reproduce con la VPN activa. */
    public static boolean mayUse(Slot slot, Mode mode, boolean vpnActive) {
        return slot != null && (slot != VPN || mode == Mode.VPN || vpnActive);
    }
}
