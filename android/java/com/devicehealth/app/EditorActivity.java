package com.devicehealth.app;

/*
 * OURS, not theirs.
 *
 * The screen that hosts their image editor. Everything drawn is theirs - their ImageEditorView
 * (lib/image-editor), their ImageEditorHudV2 and its toolbar, their RotationDialView, their
 * HSVColorSlider - and this class owns only what their own fragment's host would own: the window,
 * the picture going in, the rendered JPEG coming out, and the 18 callbacks their HUD raises.
 *
 * The one piece of logic that is ours and is not a wrapper is the model builder next to their
 * library (org.signal.imageeditor.core.model.OurEditorModelBuilder), which is theirs to expect and
 * ours to supply.
 */

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.signal.imageeditor.core.ImageEditorView;
import org.signal.imageeditor.core.model.EditorModel;
import org.signal.imageeditor.core.renderers.MultiLineTextRenderer;
import org.thoughtcrime.securesms.scribbles.ImageEditorHudV2;

import java.io.File;
import java.io.FileOutputStream;

/* AppCompatActivity, not a plain Activity, and that is the fix for their empty button glyphs: their
   layout tints every icon with app:tint (v2_media_image_editor_hud.xml: cancel and done use
   app:tint="@color/signal_dark_colorOnSurface" over a #000 vector). app:tint is an AppCompat
   attribute, honoured only when AppCompat's inflater creates the views; a plain Activity uses the
   platform inflater, drops it, and their black glyphs disappear on their grey circles. It also gives
   us the FragmentActivity base their ImageEditorFragment will need when it hosts this screen. */
public class EditorActivity extends androidx.appcompat.app.AppCompatActivity implements ImageEditorHudV2.EventListener {

  public static final String EXTRA_PATH = "path";

  private ImageEditorView    editorView;
  private ImageEditorHudV2   hud;
  private EditorModel        model;
  private org.signal.imageeditor.core.model.EditorElement mainImage;
  private org.signal.imageeditor.core.model.EditorElement selected;
  private float              initialDialScale;
  private float              minDialScaleDown;
  private float              initialDialImageDegrees;
  private String             sourcePath;
  private boolean            saved;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    /* a switched-off area closes before it builds anything (android/FEATURE-FLAGS.md) */
    if (FeatureFlags.guard(this, FeatureFlags.MEDIA_EDITOR)) {
      return;
    }
    Recents.on(this);

    /* their own dependency objects, answered by us in one place (OurCameraWiring). Their picture
       renderer goes through their glide module and their core:util bitmap helpers, and both are
       lateinit objects their app fills at startup - without this the picture never loads, so the
       canvas stays empty and every gesture has nothing to grab. The camera screen already does
       this; the editor hosts the same code, so it needs the same answers. */
    OurCameraWiring.install(getApplication());

    sourcePath = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PATH);
    if (sourcePath == null) { finish(); return; }

    Uri uri = Uri.fromFile(new File(sourcePath));

    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);

    editorView = new ImageEditorView(this);
    root.addView(editorView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    hud = new ImageEditorHudV2(this);
    hideStickerButton();
    OurEditorTheme.apply(this, hud);
    root.addView(hud, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    setContentView(root);

    OurEditorModelBuilder.Built built = OurEditorModelBuilder.forImage(uri, Color.BLACK,
            new com.bumptech.glide.request.RequestListener<Bitmap>() {
              @Override
              public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e,
                                          Object model, com.bumptech.glide.request.target.Target<Bitmap> target,
                                          boolean isFirstResource) {
                final String why = e == null ? "unknown" : String.valueOf(e.getMessage());
                runOnUiThread(new Runnable() {
                  public void run() { android.widget.Toast.makeText(EditorActivity.this, "photo load failed: " + why, android.widget.Toast.LENGTH_LONG).show(); }
                });
                return false;
              }

              @Override
              public boolean onResourceReady(Bitmap resource, Object model,
                                             com.bumptech.glide.request.target.Target<Bitmap> target,
                                             com.bumptech.glide.load.DataSource dataSource, boolean isFirstResource) {
                return false;
              }
            });
    model     = built.model;
    mainImage = built.mainImage;
    editorView.setModel(model);
    editorView.setTapListener(new ImageEditorView.TapListener() {
      @Override public void onEntityDown(org.signal.imageeditor.core.model.EditorElement e) { selected = e; }
      @Override public void onEntitySingleTap(org.signal.imageeditor.core.model.EditorElement e) { selected = e; }
      @Override public void onEntityDoubleTap(org.signal.imageeditor.core.model.EditorElement e) { selected = e; }
    });
    hud.setEventListener(this);
    /* Their HUD presents its own mode at construction (ImageEditorHudV2.kt:91-94 calls
       setMode(currentMode), and currentMode starts as Mode.NONE at :40), and presentModeNone
       (:345-351) hides allModeTools - which at :81 includes the entire button row. Their fragment
       never presents a mode for an ordinary picture either: its only enterMode calls are for the
       avatar flows (:291 CROP, :295 DRAW). The mode is supplied by their host, through the public
       setMode their fragment exposes (:176-182) - and DRAW is the mode their own code returns to
       whenever a tool is left (:386, :413) and the one the draw button enters (:104). That is the
       call we make here, and nothing else about their HUD is touched. */
    hud.setMode(ImageEditorHudV2.Mode.DRAW);
    presentToolRowOnly();
    updateHudDialRotation();
  }

  /* ---------- their HUD's callbacks ---------- */

  @Override
  public void onModeStarted(ImageEditorHudV2.Mode mode, ImageEditorHudV2.Mode previousMode) {
    editorView.setMode(ImageEditorView.Mode.MoveAndResize);
    editorView.doneTextEditing();

    if (mode != ImageEditorHudV2.Mode.CROP) {
      model.doneCrop();
    }

    model.getTrash().getFlags().setVisible(mode == ImageEditorHudV2.Mode.DELETE).persist();

    switch (mode) {
      case CROP:
        model.startCrop();
        break;
      case DRAW:
      case HIGHLIGHT:
      case BLUR:
        onBrushWidthChange();
        break;
      case TEXT:
        addText();
        break;
      default:
        break;
    }
  }

  @Override
  public void onColorChange(int color) {
    editorView.setDrawingBrushColor(color);
  }

  @Override
  public void onBrushWidthChange() {
    ImageEditorHudV2.Mode mode = hud.getMode();
    editorView.startDrawing(hud.getActiveBrushWidth(),
            mode == ImageEditorHudV2.Mode.HIGHLIGHT ? Paint.Cap.SQUARE : Paint.Cap.ROUND,
            mode == ImageEditorHudV2.Mode.BLUR);
    editorView.setDrawingBrushColor(hud.getActiveColor());
  }

  @Override
  public void onBlurFacesToggled(boolean enabled) {
    /* their blur tool has a face pass; the HUD keeps the toggle, the view draws the blur */
  }

  @Override
  public void onUndo() {
    model.undo();
    hud.setUndoAvailability(true);
  }

  @Override
  public void onClearAll() {
    model.clearUndoStack();
    recreateModel();
  }

  @Override
  public void onDelete() {
    if (selected != null) {
      editorView.deleteElement(selected);
      selected = null;
    }
  }

  @Override
  public void onSave() {
    renderAndReturn();
  }

  @Override
  public void onFlipHorizontal() {
    model.flipHorizontal();
    updateHudDialRotation();
  }

  @Override
  public void onRotate90AntiClockwise() {
    model.rotate90anticlockwise();
    updateHudDialRotation();
  }

  @Override
  public void onCropAspectLock() {
    model.setCropAspectLock(!model.isCropAspectLocked());
  }

  @Override
  public void onTextStyleToggle() {
    /* their text styles live on the text renderer; nothing to toggle with no text selected */
  }

  @Override
  public void onDialRotationGestureStarted() {
    float localScaleX = mainImage.getLocalScaleX();
    minDialScaleDown          = initialDialScale / localScaleX;
    model.pushUndoPoint();
    model.updateUndoRedoAvailabilityState();
    initialDialImageDegrees   = (float) Math.toDegrees(mainImage.getLocalRotationAngle());
  }

  @Override
  public void onDialRotationChanged(float degrees) {
    editorView.setMainImageEditorMatrixRotation(degrees - initialDialImageDegrees, minDialScaleDown);
  }

  @Override
  public void onDialRotationGestureFinished() {
    mainImage.commitEditorMatrix();
    model.postEdit(true);
    editorView.invalidate();
  }

  /** Their ImageEditorFragment.getRotationDegreesRounded(:873), same arithmetic. */
  private float getRotationDegreesRounded(org.signal.imageeditor.core.model.EditorElement element) {
    if (element == null) return 0f;
    return Math.round(Math.toDegrees(element.getLocalRotationAngle()));
  }

  /** Their ImageEditorFragment.updateHudDialRotation(:686). */
  private void updateHudDialRotation() {
    hud.setDialRotation(getRotationDegreesRounded(mainImage));
    initialDialScale = mainImage.getLocalScaleX();
  }

  @Override
  public boolean isCropAspectLocked() {
    return model != null && model.isCropAspectLocked();
  }

  @Override
  public void onRequestFullScreen(boolean fullScreen, boolean hideKeyboard) {
  }

  @Override
  public void onDone() {
    renderAndReturn();
  }

  @Override
  public void onCancel() {
    setResult(RESULT_CANCELED);
    finish();
  }

  /* ---------- ours ---------- */

  /**
   * OURS, and it exists because the state he asked for is not one their HUD has.
   *
   * Read from their layout as it ships (v2_media_image_editor_hud.xml): every button and every tool
   * is android:visibility="gone" - undo, clear all, cancel, draw, text, sticker, blur, done, the
   * colour bar, the width bar, the dial - and only image_editor_hud_color_indicator and
   * image_editor_hud_blur_toggle start visible. Their HUD then presents a mode at construction
   * (ImageEditorHudV2.kt:91-94, currentMode = Mode.NONE at :40), and the two presentations that
   * matter are presentModeNone (:345-351, in-set empty: a blank screen) and presentModeDraw
   * (:361-373, in-set = drawButtonRow + drawTools: the row AND the colour and width bars, with the
   * draw button selected). There is no presentation of theirs that shows the row with no tool
   * active. So: DRAW presents the row, and this drops the three draw controls it brings with it and
   * clears the button's selected state - the row with nothing active, which is what he asked for.
   * Nothing else about their HUD is touched; the tools come back the moment a tool is chosen.
   */
  private void presentToolRowOnly() {
    int[] drawTools = {
        R.id.image_editor_hud_draw_color_bar,
        R.id.image_editor_hud_draw_width_bar
    };
    for (int id : drawTools) {
      View v = hud.findViewById(id);
      if (v != null) v.setVisibility(View.GONE);
    }
    View draw = hud.findViewById(R.id.image_editor_hud_draw_button);
    if (draw != null) draw.setSelected(false);
  }

  /**
   * Their editor toolbar carries a sticker button that opens their sticker picker, which we do not
   * ship. It is hidden rather than left inert: their own toolbar keeps the view, we just drop it.
   */
  private void hideStickerButton() {
    View sticker = hud.findViewById(R.id.image_editor_hud_sticker_button);
    if (sticker != null) sticker.setVisibility(View.GONE);
  }

  /**
   * Their ImageEditorFragment.addText(:390), line for line: a MultiLineTextRenderer element in their
   * Z_TEXT layer, centred, selected, and their on-canvas text editing started on it.
   */
  private void addText() {
    String                             initialText = "";
    int                                color       = hud.getActiveColor();
    MultiLineTextRenderer              renderer    = new MultiLineTextRenderer(initialText, color, MultiLineTextRenderer.Mode.REGULAR);
    org.signal.imageeditor.core.model.EditorElement element = new org.signal.imageeditor.core.model.EditorElement(renderer, EditorModel.Z_TEXT);

    model.addElementCentered(element, 1);
    editorView.invalidate();

    selected = element;
    editorView.startTextEditing(element);
  }

  private void recreateModel() {
    Uri uri = Uri.fromFile(new File(sourcePath));
    OurEditorModelBuilder.Built built = OurEditorModelBuilder.forImage(uri, Color.BLACK);
    model     = built.model;
    mainImage = built.mainImage;
    editorView.setModel(model);
  }

  private void renderAndReturn() {
    if (saved) return;
    saved = true;

    final Bitmap rendered = model.render(this, new RendererTypeface());
    if (rendered == null) { setResult(RESULT_CANCELED); finish(); return; }

    File out = new File(getCacheDir(), "edited-" + System.currentTimeMillis() + ".jpg");
    try (FileOutputStream fos = new FileOutputStream(out)) {
      rendered.compress(Bitmap.CompressFormat.JPEG, 95, fos);
    } catch (Exception e) {
      setResult(RESULT_CANCELED);
      finish();
      return;
    }

    Intent result = new Intent();
    result.putExtra("path", out.getAbsolutePath());
    result.putExtra("kind", "photo");
    setResult(RESULT_OK, result);
    finish();
  }

  /** Their renderer wants a typeface provider; our app has no custom fonts, so the default. */
  private static final class RendererTypeface implements org.signal.imageeditor.core.RendererContext.TypefaceProvider {
    @Override
    public android.graphics.Typeface getSelectedTypeface(android.content.Context context,
                                                        org.signal.imageeditor.core.Renderer renderer,
                                                        org.signal.imageeditor.core.RendererContext.Invalidate invalidate) {
      return android.graphics.Typeface.DEFAULT;
    }
  }

    @Override
    protected void onPause() {
        super.onPause();
        Recents.hide(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Recents.show(this);
    }
}
