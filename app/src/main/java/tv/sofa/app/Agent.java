package tv.sofa.app;

/** Identificador (User-Agent) que la app envía al proveedor, y candado para cuentas de 1 conexión. */
final class Agent {
    /** Por defecto, un navegador: es lo que aceptan casi todos los paneles IPTV. */
    static final String DEFAULT = "Mozilla/5.0 (Linux; Android 12; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    static volatile String value = DEFAULT;
    /** True mientras se reproduce: evita que la descarga de logos use la única conexión disponible. */
    static volatile boolean playing = false;

    private Agent() {}
}
