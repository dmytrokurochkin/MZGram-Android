package org.mzgram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BulletinFactory;

import org.mzgram.glyph.GlyphConfig;
import org.mzgram.glyph.GlyphController;
import org.mzgram.core.settings.BaseCoreSettingsActivity;

public class MZGramGlyphActivity extends BaseCoreSettingsActivity {

    private int glyphEnableRow;
    private int enableDividerRow;
    private int glyphNewMessageRow;
    private int glyphScreenOffRow;
    private int glyphCallsRow;
    private int glyphRecordingRow;
    private int glyphPreviewRow;
    private int glyphDividerRow;

    public MZGramGlyphActivity() {
        super();
    }

    @Override
    public boolean onFragmentCreate() {
        GlyphConfig.init();
        return super.onFragmentCreate();
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        glyphEnableRow = addRow("enable", GlyphConfig.enabled.getKey());
        if (GlyphConfig.enabled()) {
            enableDividerRow = addRow();
            glyphNewMessageRow = addRow(GlyphConfig.onNewMessage.getKey());
            glyphScreenOffRow = GlyphConfig.onNewMessage() ? addRow(GlyphConfig.screenOffOnly.getKey()) : -1;
            glyphCallsRow = addRow(GlyphConfig.onCall.getKey());
            glyphRecordingRow = addRow(GlyphConfig.onRecording.getKey());
            glyphPreviewRow = addRow("preview", "glyphPreview");
        } else {
            enableDividerRow = -1;
            glyphNewMessageRow = -1;
            glyphScreenOffRow = -1;
            glyphCallsRow = -1;
            glyphRecordingRow = -1;
            glyphPreviewRow = -1;
        }
        glyphDividerRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.MZGlyphTitle);
    }

    @Override
    public int getSearchGuid() {
        return 31000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.deproko_baseline_lamp_filled_24;
    }

    @Override
    public String getSearchPrefix() {
        return "MZGlyph";
    }

    @Override
    protected String getKey() {
        return "mzgram_glyph";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == glyphEnableRow) {
            boolean enabled = GlyphConfig.enabled.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            if (enabled) {
                GlyphController.getInstance().init();
            } else {
                GlyphController.getInstance().shutdown();
            }
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        } else if (glyphNewMessageRow != -1 && position == glyphNewMessageRow) {
            boolean enabled = GlyphConfig.onNewMessage.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        } else if (glyphCallsRow != -1 && position == glyphCallsRow) {
            boolean enabled = GlyphConfig.onCall.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
        } else if (glyphRecordingRow != -1 && position == glyphRecordingRow) {
            boolean enabled = GlyphConfig.onRecording.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
        } else if (glyphScreenOffRow != -1 && position == glyphScreenOffRow) {
            boolean enabled = GlyphConfig.screenOffOnly.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
        } else if (glyphPreviewRow != -1 && position == glyphPreviewRow) {
            if (!GlyphController.getInstance().isSupported()) {
                BulletinFactory.of(this)
                        .createSimpleBulletin(R.raw.info, getString(R.string.MZGlyphUnsupported))
                        .show();
                return;
            }
            GlyphController.getInstance().preview();
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (position == glyphEnableRow) {
                        cell.setTextAndCheck(getString(R.string.MZGlyphEnable),
                                GlyphConfig.enabled(), false);
                    } else if (glyphNewMessageRow != -1 && position == glyphNewMessageRow) {
                        cell.setTextAndCheck(getString(R.string.MZGlyphNewMessage),
                                GlyphConfig.onNewMessage(), true);
                    } else if (glyphScreenOffRow != -1 && position == glyphScreenOffRow) {
                        cell.setTextAndCheck(getString(R.string.MZGlyphScreenOff),
                                GlyphConfig.screenOffOnly(), true);
                    } else if (glyphCallsRow != -1 && position == glyphCallsRow) {
                        cell.setTextAndCheck(getString(R.string.MZGlyphCalls),
                                GlyphConfig.onCall(), true);
                    } else if (glyphRecordingRow != -1 && position == glyphRecordingRow) {
                        cell.setTextAndCheck(getString(R.string.MZGlyphRecording),
                                GlyphConfig.onRecording(), true);
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    if (glyphPreviewRow != -1 && position == glyphPreviewRow) {
                        cell.setColors(Theme.key_windowBackgroundWhiteGrayIcon,
                                Theme.key_windowBackgroundWhiteBlackText);
                        cell.setTextAndIcon(getString(R.string.MZGlyphPreview),
                                R.drawable.deproko_baseline_lamp_filled_24, false);
                    }
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == glyphDividerRow) {
                        cell.setText(getString(R.string.MZGlyphInfo));
                        cell.setBackground(Theme.getThemedDrawable(mContext,
                                R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow));
                    }
                    break;
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (enableDividerRow != -1 && position == enableDividerRow) {
                return TYPE_SHADOW;
            } else if (glyphPreviewRow != -1 && position == glyphPreviewRow) {
                return TYPE_TEXT;
            } else if (position == glyphDividerRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_CHECK;
        }
    }
}
