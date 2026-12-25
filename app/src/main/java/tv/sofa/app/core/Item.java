package tv.sofa.app.core;

import java.util.List;

/** Un canal, una película o una serie (con sus episodios). */
public final class Item {
    public enum Kind { LIVE, MOVIE, SERIES }

    public final String name, logo, group, url, tvgId;
    public final Kind kind;
    public boolean adult;
    /** Solo en series: los episodios. */
    public List<Item> episodes;

    public Item(String name, String logo, String group, String url, String tvgId, Kind kind) {
        this.name = name;
        this.logo = logo;
        this.group = group;
        this.url = url;
        this.tvgId = tvgId;
        this.kind = kind;
    }
}
