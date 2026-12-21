package org.signal.imageeditor.core.stickers;

/** Types of feature rich stickers for the image editor. Theirs (FeatureSticker.kt). */
public enum FeatureSticker {
  DIGITAL_CLOCK("digital_clock"),
  ANALOG_CLOCK("analog_clock");

  private final String type;

  FeatureSticker(String type) { this.type = type; }

  public String getType() { return type; }

  public static FeatureSticker fromType(String type) {
    for (FeatureSticker s : values()) if (s.type.equals(type)) return s;
    throw new IllegalArgumentException("no sticker of type " + type);
  }
}
