package org.thoughtcrime.securesms.conversation;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.devicehealth.app.R;

import java.util.ArrayList;
import java.util.List;

class AttachmentKeyboardButtonAdapter extends RecyclerView.Adapter<AttachmentKeyboardButtonAdapter.ButtonViewHolder> {

  private final List<AttachmentKeyboardButton> buttons;
  private final Listener                       listener;

  private boolean wallpaperEnabled;

  AttachmentKeyboardButtonAdapter(@NonNull Listener listener) {
    this.buttons  = new ArrayList<>();
    this.listener = listener;

    setHasStableIds(true);
  }

  @Override
  public long getItemId(int position) {
    return buttons.get(position).getTitleRes();
  }

  @Override
  public @NonNull
  ButtonViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    return new ButtonViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.attachment_keyboard_button_item, parent, false));
  }

  @Override
  public void onBindViewHolder(@NonNull ButtonViewHolder holder, int position) {
    holder.bind(buttons.get(position), wallpaperEnabled, listener);
  }

  @Override
  public void onViewRecycled(@NonNull ButtonViewHolder holder) {
    holder.recycle();
  }

  @Override
  public int getItemCount() {
    return buttons.size();
  }

  public void setButtons(@NonNull List<AttachmentKeyboardButton> buttons) {
    this.buttons.clear();
    this.buttons.addAll(buttons);
    notifyDataSetChanged();
  }

  public void setWallpaperEnabled(boolean enabled) {
    if (wallpaperEnabled != enabled) {
      wallpaperEnabled = enabled;
      notifyDataSetChanged();
    }
  }

  interface Listener {
    void onClick(@NonNull AttachmentKeyboardButton button);
  }

  static class ButtonViewHolder extends RecyclerView.ViewHolder {

    private final ImageView image;
    private final TextView  title;

    public ButtonViewHolder(@NonNull View itemView) {
      super(itemView);

      this.image = itemView.findViewById(R.id.icon);
      this.title = itemView.findViewById(R.id.label);
    }

    void bind(@NonNull AttachmentKeyboardButton button, boolean wallpaperEnabled, @NonNull Listener listener) {
      image.setImageResource(button.getIconRes());
      title.setText(button.getTitleRes());

      /* OURS: the label colour is set here rather than left to the text appearance, so it is pinned
         to the surface the sheet paints. With a wallpaper set, the sheet's fill used to be a
         translucent white and this label - colorOnBackground, #E2E1E5 in the dark theme - was read
         against the wallpaper itself. The fill is now signal_background_primary (colorBackground)
         in every case, and this is that surface's on-colour, so the pair travels together. */
      title.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.signal_colorOnBackground));

      /* The icon's tint is still theirs and still lives in the layout (app:tint, which resolves from
         the theme); only the label's colour is decided here, and only because it has to be pinned to
         the surface the sheet paints. */
      itemView.setOnClickListener(v -> listener.onClick(button));
    }

    void recycle() {
      itemView.setOnClickListener(null);
    }
  }
}
