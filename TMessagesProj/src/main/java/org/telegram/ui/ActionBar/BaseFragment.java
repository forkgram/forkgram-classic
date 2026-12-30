/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Trace;
import android.text.TextUtils;
import android.view.Menu;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import androidx.annotation.CallSuper;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.GiftAuctionController;
import org.telegram.messenger.LocationController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.SecretChatHelper;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ArticleViewer;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SectionsScrollView;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.StoryViewer;
import org.telegram.ui.bots.BotWebViewAttachedSheet;
import org.telegram.ui.iv.RichCommand;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;

import java.util.ArrayList;
import java.util.HashSet;

public abstract class BaseFragment {

    // forkgram-classic: upstream callers (QrActivity, attached sheets) read
    // this flag from outside the BaseFragment hierarchy; keep public.
    public boolean isFinished;
    protected boolean finishing;
    public Dialog visibleDialog;
    protected int currentAccount = UserConfig.selectedAccount;

    public View fragmentView;
    protected INavigationLayout parentLayout;
    protected ActionBar actionBar;
    protected boolean inPreviewMode;
    protected boolean inMenuMode;
    protected boolean inBubbleMode;
    protected int classGuid;
    protected Bundle arguments;
    protected boolean hasOwnBackground = false;
    protected boolean isPaused = true;
    protected Dialog parentDialog;
    protected boolean inTransitionAnimation = false;
    protected boolean fragmentBeginToShow;
    private boolean removingFromStack;
    private PreviewDelegate previewDelegate;
    protected Theme.ResourcesProvider resourceProvider;
    private boolean isFullyVisible;
//    public ArrayList<StoryViewer> storyViewerStack;
//    public ArrayList<BotWebViewAttachedSheet> botsStack;
//
    public ArrayList<AttachedSheet> sheetsStack;

    public static interface AttachedSheet {
        public View getWindowView();
        public boolean isShown();
        public void dismiss();
        default void dismiss(boolean tabs) { dismiss(); }
        public void release();

        public boolean isFullyVisible();

        public boolean attachedToParent();

        public boolean onAttachedBackPressed();
        public boolean showDialog(Dialog dialog);

        public void setKeyboardHeightFromParent(int keyboardHeight);

        public boolean isAttachedLightStatusBar();
        public int getNavigationBarColor(int color);

        public void setOnDismissListener(Runnable onDismiss);

        default void setLastVisible(boolean lastVisible) {};

        // forkgram-classic: upstream OAuthSheet expects the attached sheet
        // to expose its own bulletin factory. Default to null; concrete
        // sheets can override if they actually own a factory.
        default org.telegram.ui.Components.BulletinFactory getBulletinFactory() {
            return null;
        }
    }

    public static interface AttachedSheetWindow {}

    @Nullable
    public StoryViewer getLastStoryViewer() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return null;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i) instanceof StoryViewer && sheetsStack.get(i).isShown()) {
                return (StoryViewer) sheetsStack.get(i);
            }
        }
        return null;
    }

    public AttachedSheet getLastSheet() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return null;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i).isShown()) {
                return sheetsStack.get(i);
            }
        }
        return null;
    }

    public boolean hasStoryViewer() {
        return getLastStoryViewer() != null;
    }

    public boolean hasSheet() {
        return sheetsStack != null && !sheetsStack.isEmpty();
    }

    public boolean hasShownSheet() {
        if (!hasSheet()) return false;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i).isShown()) {
                return true;
            }
        }
        return false;
    }

    public boolean hasShownFullyVisibleSheet() {
        if (!hasSheet()) return false;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i).isShown() && sheetsStack.get(i).isFullyVisible()) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasSheets(BaseFragment fragment) {
        if (fragment == null) return false;
        if (fragment.hasShownSheet()) return true;
        if (!(fragment.getParentLayout() instanceof ActionBarLayout)) return false;
        final BaseFragment sheetFragment = ((ActionBarLayout) fragment.getParentLayout()).getSheetFragment(false);
        return sheetFragment != null && sheetFragment.hasShownSheet();
    }

    public static boolean hasFullyVisibleSheets(BaseFragment fragment) {
        if (fragment == null) return false;
        if (fragment.hasShownFullyVisibleSheet()) return true;
        if (!(fragment.getParentLayout() instanceof ActionBarLayout)) return false;
        final BaseFragment sheetFragment = ((ActionBarLayout) fragment.getParentLayout()).getSheetFragment(false);
        return sheetFragment != null && sheetFragment.hasShownFullyVisibleSheet();
    }

    public void clearSheets() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            sheetsStack.get(i).dismiss(true);
        }
        sheetsStack.clear();
    }

    public BaseFragment() {
        classGuid = ConnectionsManager.generateClassGuid();
    }

    public BaseFragment(Bundle args) {
        arguments = args;
        classGuid = ConnectionsManager.generateClassGuid();
    }

    public void setCurrentAccount(int account) {
        if (fragmentView != null) {
            throw new IllegalStateException("trying to set current account when fragment UI already created");
        }
        currentAccount = account;
    }

    public boolean hasOwnBackground() {
        return hasOwnBackground;
    }

    public void setHasOwnBackground(boolean hasOwnBackground) {
        this.hasOwnBackground = hasOwnBackground;
    }

    public boolean getFragmentBeginToShow() {
        return fragmentBeginToShow;
    }

    public ActionBar getActionBar() {
        return actionBar;
    }

    public View getFragmentView() {
        return fragmentView;
    }

    public void setFragmentView(View fragmentView) {
        this.fragmentView = fragmentView;
    }

    protected final GlassEngine glassEngine = new GlassEngine();
    protected SimpleActionBar simpleActionBar;
    protected View navigationBarFadeView;
    protected Insets mSystemInsets = Insets.NONE;

    public View performCreateView(Context context) {
        if (!BuildConfig.DEBUG_PRIVATE_VERSION) {
            return performCreateViewImpl(context);
        }

        final String className = getClass().getSimpleName();
        final String sectionNameBase = "Fragment#createView#";
        final String sectionName = TextUtils.isEmpty(className) ? sectionNameBase : (sectionNameBase + className);
        Trace.beginSection(sectionName);
        try {
            return performCreateViewImpl(context);
        } finally {
            Trace.endSection();
        }
    }

    private View performCreateViewImpl(Context context) {
        final View view = createView(context);
        if (useSimpleActionBar()) {
            final RecyclerListView listViewForGlass = getListViewForSimpleGlass();
            final SectionsScrollView scrollViewForGlass = getScrollViewForSimpleGlass();

            listViewForSimpleGlass = listViewForGlass != null ? listViewForGlass : scrollViewForGlass;
            if (listViewForSimpleGlass != null && view instanceof FrameLayout) {
                final BaseFragmentSimpleGlass simpleGlass = getBaseSimpleGlass();

                final View header = simpleActionBar != null ? simpleActionBar : actionBar;
                if (listViewForGlass != null) {
                    simpleGlass.setViews((FrameLayout) view, listViewForGlass, header, resourceProvider);
                } else if (scrollViewForGlass != null) {
                    simpleGlass.setViews((FrameLayout) view, scrollViewForGlass, header, resourceProvider);
                }

                if (useFadeDrawableForActionBar() && header != null) {
                    header.setBackground(simpleGlass.createActionBarFadeDrawable(header));
                }
                setSimpleActionBarListParams(listViewForSimpleGlass, mSystemInsets.top, mSystemInsets.bottom, 0);

                if (drawEdgeNavigationBar()) {
                    navigationBarFadeView = new View(context);
                    navigationBarFadeView.setBackground(simpleGlass.createNavigationBarFadeDrawable(navigationBarFadeView));
                    FrameLayout.LayoutParams lp = LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.BOTTOM);
                    lp.height = mSystemInsets.bottom;
                    ((FrameLayout) view).addView(navigationBarFadeView, lp);
                }
            }
        }
        onViewCreated(view);
        return view;
    }

    @CallSuper
    protected void onViewCreated(View view) {
        glassEngine.setRoot(view);
    }

    protected View createView(Context context) {
        return null;
    }

    public Bundle getArguments() {
        return arguments;
    }

    public int getCurrentAccount() {
        return currentAccount;
    }

    public int getClassGuid() {
        return classGuid;
    }

    public boolean isSwipeBackEnabled(MotionEvent event) {
        return true;
    }

    // Whether a swipe at this touch position is allowed to open the left navigation drawer.
    // Fragments that consume horizontal swipes themselves (e.g. folder switching) can restrict
    // drawer opening to the left screen edge so the rest of the area stays free for their gesture.
    public boolean isDrawerOpenSwipeEnabled(MotionEvent event) {
        return true;
    }

    public void setInBubbleMode(boolean value) {
        inBubbleMode = value;
    }

    public boolean isInBubbleMode() {
        return inBubbleMode;
    }

    public boolean isInPreviewMode() {
        return inPreviewMode;
    }

    public boolean getInPassivePreviewMode() {
        return parentLayout != null && parentLayout.isInPassivePreviewMode();
    }

    public boolean isActionBarCrossfadeEnabled() {
        return actionBar != null;
    }

    public INavigationLayout.BackButtonState getBackButtonState() {
        return actionBar != null ? actionBar.getBackButtonState() : null;
    }

    public void setInPreviewMode(boolean value) {
        inPreviewMode = value;
        if (actionBar != null) {
            if (inPreviewMode) {
                actionBar.setOccupyStatusBar(false);
            } else {
                actionBar.setOccupyStatusBar(Build.VERSION.SDK_INT >= 21);
            }
        }
    }

    public void setInMenuMode(boolean value) {
        inMenuMode = value;
    }

    public void onPreviewOpenAnimationEnd() {
    }

    protected boolean hideKeyboardOnShow() {
        return true;
    }

    public void clearViews() {
        if (fragmentView != null) {
            ViewGroup parent = (ViewGroup) fragmentView.getParent();
            if (parent != null) {
                try {
                    onRemoveFromParent();
                    parent.removeViewInLayout(fragmentView);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            fragmentView = null;
        }
        if (actionBar != null) {
            ViewGroup parent = (ViewGroup) actionBar.getParent();
            if (parent != null) {
                try {
                    parent.removeViewInLayout(actionBar);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            actionBar = null;
        }
        if (simpleActionBar != null) {
            AndroidUtilities.removeFromParent(simpleActionBar);
            simpleActionBar = null;
        }
        if (simpleMenuOverlay != null) {
            simpleMenuOverlay.close(false);
            simpleMenuOverlay = null;
        }
        navigationBarFadeView = null;
        listViewForSimpleGlass = null;
        clearSheets();
        parentLayout = null;
    }

    public void onRemoveFromParent() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return;
        updateSheetsVisibility();
    }

    public void setParentFragment(BaseFragment fragment) {
        setParentLayout(fragment.parentLayout);
        fragmentView = createView(parentLayout.getView().getContext());
    }

    public void setParentLayout(INavigationLayout layout) {
        if (parentLayout != layout) {
            parentLayout = layout;
            inBubbleMode = parentLayout != null && parentLayout.isInBubbleMode();
            if (fragmentView != null) {
                ViewGroup parent = (ViewGroup) fragmentView.getParent();
                if (parent != null) {
                    try {
                        onRemoveFromParent();
                        parent.removeViewInLayout(fragmentView);
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                }
                if (parentLayout != null && parentLayout.getView().getContext() != fragmentView.getContext()) {
                    fragmentView = null;
                    clearSheets();
                }
            }
            if (actionBar != null) {
                boolean differentParent = parentLayout != null && parentLayout.getView().getContext() != actionBar.getContext();
                if (actionBar.shouldAddToContainer() || differentParent) {
                    ViewGroup parent = (ViewGroup) actionBar.getParent();
                    if (parent != null) {
                        try {
                            parent.removeViewInLayout(actionBar);
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    }
                }
                if (differentParent) {
                    actionBar = null;
                }
            }
            if (simpleActionBar != null && parentLayout != null && parentLayout.getView().getContext() != simpleActionBar.getContext()) {
                AndroidUtilities.removeFromParent(simpleActionBar);
                simpleActionBar = null;
            }
            if (parentLayout != null && useSimpleActionBar()) {
                if (simpleActionBar == null) {
                    simpleActionBar = createSimpleActionBar(parentLayout.getView().getContext());
                    simpleActionBar.setMenuOverlayProvider(this::getSimpleMenuOverlay);
                }
            } else if (parentLayout != null && actionBar == null) {
                actionBar = createActionBar(parentLayout.getView().getContext());
                if (actionBar != null) {
                    actionBar.parentFragment = this;
                }
            }
        }
    }

    /**
     * Screens with simple glass header return true to get {@link #simpleActionBar} instead of {@link #actionBar}.
     * Warn: the result must not change after the fragment is created.
     */
    protected boolean useSimpleActionBar() {
        return false;
    }

    public SimpleActionBar createSimpleActionBar(Context context) {
        final SimpleActionBar simpleActionBar = new SimpleActionBar(context, getResourceProvider());
        if (inPreviewMode || inBubbleMode || parentLayout != null && parentLayout.isLayersLayout()) {
            simpleActionBar.setOccupyStatusBar(false);
        }
        return simpleActionBar;
    }

    protected final void useClassicSimpleActionBar(boolean solidHeader) {
        if (simpleActionBar != null) {
            simpleActionBar.useClassicStyle(solidHeader);
        }
    }

    protected final void setSimpleActionBarListParams(ViewGroup listView, int insetTop, int insetBottom, int extraBottom) {
        if (simpleActionBar == null || !simpleActionBar.hasClassicSolidHeader()) {
            BaseFragmentSimpleGlass.setListViewParams(listView, insetTop, insetBottom, ActionBar.getCurrentActionBarHeight(), extraBottom);
            return;
        }
        // [classic] #148: place rows below the part of the header that actually draws a solid fill.
        final int top = simpleActionBar.getClassicHeaderBottom();
        final int overscanBottom = BaseFragmentSimpleGlass.getOverscan(insetBottom);
        AndroidUtilities.setViewLayoutMargins(listView, 0, top, 0, -overscanBottom);
        listView.setPadding(0, 0, 0, insetBottom + extraBottom + overscanBottom);
    }

    @Nullable
    public SimpleActionBar getSimpleActionBar() {
        return simpleActionBar;
    }

    private SimpleActionBarMenuOverlay simpleMenuOverlay;

    /**
     * The layer where the menus of {@link #simpleActionBar} open, above the content and the header.
     * Created on first use in the root {@link FrameLayout} of the screen (or the parent of the header).
     */
    @Nullable
    private BaseFragment simpleMenuOverlayHost;

    /**
     * A fragment shown inside another one (a page of the main tabs) opens its menus in the host's overlay:
     * over the host's views too (the tabs), dimmed with the rest of the screen.
     */
    public void setSimpleMenuOverlayHost(@Nullable BaseFragment host) {
        simpleMenuOverlayHost = host;
    }

    @Nullable
    public SimpleActionBarMenuOverlay getSimpleMenuOverlay() {
        if (simpleMenuOverlayHost != null && simpleMenuOverlayHost.fragmentView != null) {
            return simpleMenuOverlayHost.getSimpleMenuOverlay();
        }
        final ViewGroup root;
        if (fragmentView instanceof FrameLayout) {
            root = (ViewGroup) fragmentView;
        } else if (simpleActionBar != null && simpleActionBar.getParent() instanceof FrameLayout) {
            root = (ViewGroup) simpleActionBar.getParent();
        } else {
            return null;
        }
        if (simpleMenuOverlay == null || simpleMenuOverlay.getParent() != root) {
            if (simpleMenuOverlay != null) {
                simpleMenuOverlay.close(false);
                AndroidUtilities.removeFromParent(simpleMenuOverlay);
            }
            simpleMenuOverlay = new SimpleActionBarMenuOverlay(root.getContext());
            root.addView(simpleMenuOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return simpleMenuOverlay;
    }

    @Nullable
    private SimpleButtonMenuHost simpleButtonMenuHost;

    /**
     * Shows the menu of {@code options} growing out of {@code button}, a button of the content without glass of its own
     * (an icon, a value of a row), on the glass of this screen's simple header; as a popup on other screens.
     * With {@code down} the menu grows down out of the button and rises over it only as far as it has to.
     */
    public void showSimpleMenu(View button, ItemOptions options, boolean down) {
        showSimpleMenu(button, options, down, 0, 0);
    }

    /** As {@link #showSimpleMenu(View, ItemOptions, boolean)}, the open menu moved by {@code shiftX, shiftY} px. */
    public void showSimpleMenu(View button, ItemOptions options, boolean down, int shiftX, int shiftY) {
        if (!(options.getLayout() instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) || !showSimpleMenu(button, null, shiftX, shiftY, (ActionBarPopupWindow.ActionBarPopupWindowLayout) options.getLayout(), down, null)) {
            options.show();
            return;
        }
        // without a popup window ItemOptions#dismiss only runs this
        options.setOnDismiss(() -> closeOpenMenuOverlay(true));
    }

    /**
     * As {@link #showSimpleMenu(View, ItemOptions, boolean)} for a ready menu layout (without a background of its own);
     * false when this screen has no simple glass or the button is not laid out, then nothing is shown.
     */
    public boolean showSimpleMenu(View button, ActionBarPopupWindow.ActionBarPopupWindowLayout content, boolean down, @Nullable Runnable onClosed) {
        return showSimpleMenu(button, null, 0, 0, content, down, onClosed);
    }

    /**
     * As {@link #showSimpleMenu(View, ActionBarPopupWindow.ActionBarPopupWindowLayout, boolean, Runnable)}, the glass
     * starting at {@code startRect} of the button (null for the whole button), the open menu moved by {@code shiftX, shiftY} px.
     */
    public boolean showSimpleMenu(View button, @Nullable RectF startRect, int shiftX, int shiftY, ActionBarPopupWindow.ActionBarPopupWindowLayout content, boolean down, @Nullable Runnable onClosed) {
        if (simpleGlass == null || simpleActionBar == null || !button.isAttachedToWindow() || button.getWidth() <= 0) {
            return false;
        }
        final SimpleActionBarMenuOverlay overlay = getSimpleMenuOverlay();
        if (overlay == null) {
            return false;
        }
        if (overlay.isOpened()) {
            return true;
        }
        if (simpleButtonMenuHost == null) {
            simpleButtonMenuHost = new SimpleButtonMenuHost(overlay, simpleGlass, getResourceProvider());
        }
        simpleButtonMenuHost.setButton(button);
        simpleButtonMenuHost.setMenuDown(down);
        simpleButtonMenuHost.setStartRect(startRect);
        simpleButtonMenuHost.setMenuShift(shiftX, shiftY);
        overlay.setOnClosed(onClosed);
        overlay.open(simpleButtonMenuHost, content);
        return true;
    }

    public ActionBar createActionBar(Context context) {
        ActionBar actionBar = new ActionBar(context, getResourceProvider());
        actionBar.setBackgroundColor(getThemedColor(Theme.key_actionBarDefault));
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_actionBarDefaultSelector), false);
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_actionBarActionModeDefaultSelector), true);
        actionBar.setItemsColor(getThemedColor(Theme.key_actionBarDefaultIcon), false);
        actionBar.setItemsColor(getThemedColor(Theme.key_actionBarActionModeDefaultIcon), true);
        if (inPreviewMode || inBubbleMode) {
            actionBar.setOccupyStatusBar(false);
        }
        return actionBar;
    }

    public void movePreviewFragment(float dy) {
        parentLayout.movePreviewFragment(dy);
    }

    public void finishPreviewFragment() {
        if (parentLayout != null) {
            parentLayout.finishPreviewFragment();
        }
    }

    public void finishFragment() {
        if (parentDialog != null) {
            parentDialog.dismiss();
            return;
        }
        if (inPreviewMode && previewDelegate != null) {
            previewDelegate.finishFragment();
        } else {
            finishFragment(true);
        }
    }

    public void setFinishing(boolean finishing) {
        this.finishing = finishing;
    }

    public boolean finishFragment(boolean animated) {
        if (isFinished || parentLayout == null) {
            return false;
        }
        finishing = true;
        parentLayout.closeLastFragment(animated);
        return true;
    }

    public void removeSelfFromStack() {
        removeSelfFromStack(false);
    }

    public void removeSelfFromStack(boolean immediate) {
        if (isFinished || parentLayout == null) {
            return;
        }
        if (parentDialog != null) {
            parentDialog.dismiss();
            return;
        }
        parentLayout.removeFragmentFromStack(this, immediate);
    }

    public boolean allowFinishFragmentInsteadOfRemoveFromStack() {
        return true;
    }

    protected boolean isFinishing() {
        return finishing;
    }

    public boolean onFragmentCreate() {
        return true;
    }

    @CallSuper
    public void onFragmentDestroy() {
        getConnectionsManager().cancelRequestsForGuid(classGuid);
        getMessagesStorage().cancelTasksForGuid(classGuid);
        isFinished = true;
        if (actionBar != null) {
            actionBar.setEnabled(false);
        }

        if (hasForceLightStatusBar() && !AndroidUtilities.isTablet() && getParentLayout().getLastFragment() == this && getParentActivity() != null && !finishing) {
            AndroidUtilities.setLightStatusBar(getParentActivity().getWindow(), Theme.getColor(Theme.key_actionBarDefault) == Color.WHITE);
        }

        if (sheetsStack != null) {
            for (int i = sheetsStack.size() - 1; i >= 0; --i) {
                AttachedSheet sheet = sheetsStack.get(i);
                sheet.setLastVisible(false);
                sheet.dismiss(true);
                sheetsStack.remove(i);
            }
        }
    }

    public boolean needDelayOpenAnimation() {
        return false;
    }

    protected void resumeDelayedFragmentAnimation() {
        if (parentLayout != null) {
            parentLayout.resumeDelayedFragmentAnimation();
        }
    }

    public void onUserLeaveHint() {}

    @CallSuper
    public void onResume() {
        isPaused = false;
        if (actionBar != null) {
            actionBar.onResume();
        }
        if (getLastStoryViewer() != null) {
            getLastStoryViewer().onResume();
            getLastStoryViewer().updatePlayingMode();
        }
    }

    @CallSuper
    public void onPause() {
        if (actionBar != null) {
            actionBar.onPause();
        }
        isPaused = true;
        try {
            if (visibleDialog != null && visibleDialog.isShowing() && dismissDialogOnPause(visibleDialog)) {
                visibleDialog.dismiss();
                visibleDialog = null;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (getLastStoryViewer() != null) {
            getLastStoryViewer().onPause();
            getLastStoryViewer().updatePlayingMode();
        }
    }

    public void setPaused(boolean paused) {
        if (isPaused == paused) {
            return;
        }

        if (paused) {
            onPause();
        } else {
            onResume();
        }
    }

    public boolean isPaused() {
        return isPaused;
    }

    public BaseFragment getFragmentForAlert(int offset) {
        if (parentLayout == null || parentLayout.getFragmentStack().size() <= 1 + offset) {
            return this;
        }
        return parentLayout.getFragmentStack().get(parentLayout.getFragmentStack().size() - 2 - offset);
    }

    public void onConfigurationChanged(android.content.res.Configuration newConfig) {

    }

    // forkgram-classic: upstream callers pass a `boolean invoked` flag that
    // indicates whether the back gesture has been consumed. Classic fragments
    // don't care — forward to the no-arg method.
    public boolean closeOpenMenuOverlay(boolean invoked) {
        if (simpleMenuOverlay != null && simpleMenuOverlay.isOpened()) {
            if (invoked) simpleMenuOverlay.close(true);
            return true;
        }
        return false;
    }

    public boolean onBackPressed(boolean invoked) {
        if (closeOpenMenuOverlay(invoked)) return false;
        if (simpleActionBar != null && simpleActionBar.onBackPressed()) {
            return false;
        }
        return onBackPressed();
    }

    public boolean onBackPressed() {
        if (closeSheet()) {
            return false;
        }
        return true;
    }

    public boolean closeSheet() {
        if (sheetsStack != null) {
            for (int i = sheetsStack.size() - 1; i >= 0; --i) {
                if (sheetsStack.get(i).isShown()) {
                    return sheetsStack.get(i).onAttachedBackPressed();
                }
            }
        }
        return false;
    }

    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {

    }

    public void onRequestPermissionsResultFragment(int requestCode, String[] permissions, int[] grantResults) {

    }

    public void saveSelfArgs(Bundle args) {

    }

    public void restoreSelfArgs(Bundle args) {

    }

    public boolean isLastFragment() {
        return parentLayout != null && parentLayout.getLastFragment() == this;
    }

    public INavigationLayout getParentLayout() {
        return parentLayout;
    }

    public FrameLayout getLayoutContainer() {
        if (fragmentView != null) {
            final ViewParent parent = fragmentView.getParent();
            if (parent instanceof FrameLayout) {
                return (FrameLayout) parent;
            }
        }
        return null;
    }

    public boolean presentFragmentAsPreview(BaseFragment fragment) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragmentAsPreview(fragment);
    }

    public boolean presentFragmentAsPreviewWithMenu(BaseFragment fragment, ActionBarPopupWindow.ActionBarPopupWindowLayout menu) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragmentAsPreviewWithMenu(fragment, menu);
    }

    public boolean presentFragment(BaseFragment fragment) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(fragment);
    }

    public boolean presentFragment(BaseFragment fragment, boolean removeLast) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(fragment, removeLast);
    }

    public boolean presentFragment(BaseFragment fragment, boolean removeLast, boolean forceWithoutAnimation) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(fragment, removeLast, forceWithoutAnimation, true, false, null);
    }

    public boolean presentFragment(INavigationLayout.NavigationParams params) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(params);
    }

    public Activity getParentActivity() {
        if (parentLayout != null) {
            return parentLayout.getParentActivity();
        }
        return null;
    }

    public Context getContext() {
        return getParentActivity();
    }

    protected void setParentActivityTitle(CharSequence title) {
        Activity activity = getParentActivity();
        if (activity != null) {
            activity.setTitle(title);
        }
    }

    public void startActivityForResult(final Intent intent, final int requestCode) {
        if (parentLayout != null) {
            parentLayout.startActivityForResult(intent, requestCode);
        }
    }

    public void dismissCurrentDialog() {
        if (visibleDialog == null) {
            return;
        }
        try {
            visibleDialog.dismiss();
            visibleDialog = null;
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public boolean dismissDialogOnPause(Dialog dialog) {
        return true;
    }

    public boolean canBeginSlide() {
        return true;
    }

    public void onBeginSlide() {
        try {
            if (visibleDialog != null && visibleDialog.isShowing()) {
                visibleDialog.dismiss();
                visibleDialog = null;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (actionBar != null) {
            actionBar.onPause();
        }
    }

    public void onSlideProgress(boolean isOpen, float progress) {

    }

    public void onSlideProgressFront(boolean isOpen, float progress) {

    }

    public void onTransitionAnimationProgress(boolean isOpen, float progress) {

    }

    public void onTransitionAnimationStart(boolean isOpen, boolean backward) {
        inTransitionAnimation = true;
        if (isOpen) {
            fragmentBeginToShow = true;
        }
    }

    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        inTransitionAnimation = false;
    }

    public void onBecomeFullyVisible() {
        isFullyVisible = true;
        AccessibilityManager mgr = (AccessibilityManager) ApplicationLoader.applicationContext.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (mgr.isEnabled()) {
            ActionBar actionBar = getActionBar();
            if (actionBar != null) {
                String title = actionBar.getTitle();
                if (!TextUtils.isEmpty(title)) {
                    setParentActivityTitle(title);
                }
            }
        }
        if (fullyVisibleListener != null) {
            Runnable c = fullyVisibleListener;
            fullyVisibleListener = null;
            c.run();
        }
        updateSheetsVisibility();
    }

    private void updateSheetsVisibility() {
        if (sheetsStack == null) return;
        for (int i = 0; i < sheetsStack.size(); ++i) {
            AttachedSheet sheet = sheetsStack.get(i);
            sheet.setLastVisible(i == sheetsStack.size() - 1 && isFullyVisible);
        }
    }

    private Runnable fullyVisibleListener;
    public void whenFullyVisible(Runnable callback) {
        fullyVisibleListener = callback;
    }

    public int getPreviewHeight() {
        return LayoutHelper.MATCH_PARENT;
    }

    public void onBecomeFullyHidden() {
        isFullyVisible = false;
        updateSheetsVisibility();
    }

    public AnimatorSet onCustomTransitionAnimation(boolean isOpen, Runnable callback) {
        return null;
    }

    public void onLowMemory() {

    }

    public Dialog showDialog(Dialog dialog) {
        return showDialog(dialog, false, null);
    }

    public Dialog showDialog(Dialog dialog, Dialog.OnDismissListener onDismissListener) {
        return showDialog(dialog, false, onDismissListener);
    }

    public Dialog showDialog(Dialog dialog, boolean allowInTransition, final Dialog.OnDismissListener onDismissListener) {
        if (dialog == null || parentLayout == null || parentLayout.isTransitionAnimationInProgress() || parentLayout.isSwipeInProgress() || !allowInTransition && parentLayout.checkTransitionAnimation()) {
            return null;
        }
        if (sheetsStack != null) {
            for (int i = sheetsStack.size() - 1; i >= 0; --i) {
                if (sheetsStack.get(i).isShown()) {
                    if (sheetsStack.get(i).showDialog(dialog)) {
                        return dialog;
                    }
                }
            }
        }
        try {
            if (visibleDialog != null) {
                visibleDialog.dismiss();
                visibleDialog = null;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        try {
            visibleDialog = dialog;
            visibleDialog.setCanceledOnTouchOutside(true);
            visibleDialog.setOnDismissListener(dialog1 -> {
                if (onDismissListener != null) {
                    onDismissListener.onDismiss(dialog1);
                }
                onDialogDismiss((Dialog) dialog1);
                if (dialog1 == visibleDialog) {
                    visibleDialog = null;
                }
            });
            visibleDialog.show();
            return visibleDialog;
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    protected void onDialogDismiss(Dialog dialog) {

    }

    protected void onPanTranslationUpdate(float y) {

    }

    protected void onPanTransitionStart() {

    }

    protected void onPanTransitionEnd() {

    }

    public Dialog getVisibleDialog() {
        return visibleDialog;
    }

    public void setVisibleDialog(Dialog dialog) {
        visibleDialog = dialog;
    }

    public boolean extendActionMode(Menu menu) {
        return false;
    }

    /**
     * Called on every theme color update (each frame of a theme animation, and after a theme change), after the views
     * of every window were updated by {@link ThemeBind#updateAll}. Recolor here whatever is not a view binding or a
     * {@link Theme.Colorable}: map styles, popup menus, cached bitmaps, ...
     */
    public void onThemeColorsChanged() {
    }

    /** theme editor: color keys this page shows that no ThemeBind binding / Theme.Colorable view on screen reports */
    public void addThemeColorKeys(HashSet<Integer> keys) {
    }

    public ArrayList<ThemeDescription> getThemeDescriptions() {
        return new ArrayList<>();
    }

    public AccountInstance getAccountInstance() {
        return AccountInstance.getInstance(currentAccount);
    }

    public MessagesController getMessagesController() {
        return getAccountInstance().getMessagesController();
    }

    protected ContactsController getContactsController() {
        return getAccountInstance().getContactsController();
    }

    public MediaDataController getMediaDataController() {
        return getAccountInstance().getMediaDataController();
    }

    public ConnectionsManager getConnectionsManager() {
        return getAccountInstance().getConnectionsManager();
    }

    public LocationController getLocationController() {
        return getAccountInstance().getLocationController();
    }

    protected NotificationsController getNotificationsController() {
        return getAccountInstance().getNotificationsController();
    }

    public MessagesStorage getMessagesStorage() {
        return getAccountInstance().getMessagesStorage();
    }

    public SendMessagesHelper getSendMessagesHelper() {
        return getAccountInstance().getSendMessagesHelper();
    }

    public FileLoader getFileLoader() {
        return getAccountInstance().getFileLoader();
    }

    // forkgram-classic: upstream DialogsActivity (and others) queries the
    // per-account gift-auction controller via this BaseFragment helper.
    public GiftAuctionController getGiftAuctionsController() {
        return getAccountInstance().getGiftAuctionsController();
    }

    // forkgram-classic: upstream DialogsActivity overrides this to push the
    // title overlay into the dialog-stories cell as well; the base impl just
    // forwards to the action bar.
    public void setTitleOverlayText(String title, int titleId, Runnable action) {
        if (actionBar != null) {
            actionBar.setTitleOverlayText(title, titleId, action);
        }
    }

    // forkgram-classic: upstream ViewPagerActivity overrides this guard;
    // base impl gates the overlay on whether the action bar is attached.
    public void setTitleOverlayTextIfActionBarAttached(String title, int titleId, Runnable action) {
        if (actionBar != null && actionBar.shouldAddToContainer()) {
            setTitleOverlayText(title, titleId, action);
        }
    }

    // forkgram-classic: upstream callers (ViewPagerActivity, sheets,
    // story viewer) request a re-evaluation of the status/nav bar tints
    // after content changes. The classic action bar drives those colours
    // itself — accept as a no-op extension point.
    public void checkSystemBarColors() {
    }

    protected SecretChatHelper getSecretChatHelper() {
        return getAccountInstance().getSecretChatHelper();
    }

    public DownloadController getDownloadController() {
        return getAccountInstance().getDownloadController();
    }

    protected SharedPreferences getNotificationsSettings() {
        return getAccountInstance().getNotificationsSettings();
    }

    public NotificationCenter getNotificationCenter() {
        return getAccountInstance().getNotificationCenter();
    }

    public MediaController getMediaController() {
        return MediaController.getInstance();
    }

    public UserConfig getUserConfig() {
        return getAccountInstance().getUserConfig();
    }

    public void setFragmentPanTranslationOffset(int offset) {
        if (parentLayout != null) {
            parentLayout.setFragmentPanTranslationOffset(offset);
        }
    }

    public void saveKeyboardPositionBeforeTransition() {

    }

    // forkgram-classic: upstream MainTabsActivity calls this from outside
    // the BaseFragment hierarchy; relax to public.
    public Animator getCustomSlideTransition(boolean topFragment, boolean backAnimation, float distanceToMove) {
        return null;
    }

    protected boolean shouldOverrideSlideTransition(boolean topFragment, boolean backAnimation) {
        return false;
    }

    public void prepareFragmentToSlide(boolean topFragment, boolean beginSlide) {

    }

    public void setProgressToDrawerOpened(float v) {

    }

    public INavigationLayout[] showAsSheet(BaseFragment fragment) {
        return showAsSheet(fragment, null);
    }

    public INavigationLayout[] showAsSheet(BaseFragment fragment, BottomSheetParams params) {
        if (getParentActivity() == null) {
            return null;
        }
        BottomSheet[] bottomSheet = new BottomSheet[1];
        INavigationLayout[] actionBarLayout = new INavigationLayout[]{INavigationLayout.newLayout(getParentActivity(), false, () -> bottomSheet[0])};
        actionBarLayout[0].setIsSheet(true);
        LaunchActivity.instance.sheetFragmentsStack.add(actionBarLayout[0]);
        fragment.onTransitionAnimationStart(true, false);
        bottomSheet[0] = new BottomSheet(getParentActivity(), true, fragment.getResourceProvider()) {
            {
                occupyNavigationBar = params != null && params.occupyNavigationBar;
                drawNavigationBar = !occupyNavigationBar;
                actionBarLayout[0].setFragmentStack(new ArrayList<>());
                actionBarLayout[0].addFragmentToStack(fragment);
                actionBarLayout[0].showLastFragment();
                actionBarLayout[0].getView().setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, 0);
                ViewGroup view = actionBarLayout[0].getView();
                containerView = view;
                setApplyBottomPadding(false);
                setOnDismissListener(dialog -> {
                    fragment.onPause();
                    fragment.onFragmentDestroy();
                    if (params != null && params.onDismiss != null) {
                        params.onDismiss.run();
                    }
                });
            }

            @Override
            protected void onCreate(Bundle savedInstanceState) {
                super.onCreate(savedInstanceState);
                actionBarLayout[0].setWindow(bottomSheet[0].getWindow());
                if (params == null || !params.occupyNavigationBar) {
                    fixNavigationBar(Theme.getColor(Theme.key_dialogBackgroundGray, fragment.getResourceProvider()));
                } else {
                    AndroidUtilities.setLightNavigationBar(bottomSheet[0], true);
                }
                AndroidUtilities.setLightStatusBar(getWindow(), fragment.isLightStatusBar());
                fragment.onBottomSheetCreated();
            }

            @Override
            protected boolean canDismissWithSwipe() {
                return false;
            }

            @Override
            protected boolean canSwipeToBack(MotionEvent event) {
                if (params != null && params.transitionFromLeft && actionBarLayout[0] != null && actionBarLayout[0].getFragmentStack().size() <= 1) {
                    if (actionBarLayout[0].getFragmentStack().size() == 1) {
                        BaseFragment lastFragment = actionBarLayout[0].getFragmentStack().get(0);
                        if (!lastFragment.isSwipeBackEnabled(event)) {
                            return false;
                        }
                        // as in ActionBarLayout: a row that can scroll back under the finger takes the swipe
                        final View root = lastFragment.getFragmentView();
                        if (event != null && root instanceof ViewGroup && root.isAttachedToWindow()) {
                            final int[] location = new int[2];
                            root.getLocationOnScreen(location);
                            if (ActionBarLayout.findScrollingChild((ViewGroup) root, event.getRawX() - location[0], event.getRawY() - location[1]) != null) {
                                return false;
                            }
                        }
                    }
                    return true;
                }
                return false;
            }

            @Override
            public void onBackPressed() {
                if (actionBarLayout[0] == null || actionBarLayout[0].getFragmentStack().size() <= 1) {
                    super.onBackPressed();
                } else {
                    actionBarLayout[0].onBackPressed();
                }
            }

            @Override
            public void dismiss() {
                if (!isDismissed()) {
                    if (params != null && params.onPreFinished != null) {
                        params.onPreFinished.run();
                    }
                }
                super.dismiss();
                LaunchActivity.instance.sheetFragmentsStack.remove(actionBarLayout[0]);
                actionBarLayout[0] = null;
            }

            @Override
            public void onOpenAnimationEnd() {
                fragment.onTransitionAnimationEnd(true, false);
                if (params != null && params.onOpenAnimationFinished != null) {
                    params.onOpenAnimationFinished.run();
                }
            }

            @Override
            protected void onInsetsChanged() {
                if (actionBarLayout[0] != null) {
                    for (BaseFragment baseFragment : actionBarLayout[0].getFragmentStack()) {
                        if (baseFragment.getFragmentView() != null) {
                            baseFragment.getFragmentView().requestLayout();
                        }
                    }
                }
            }
        };
        if (params != null) {
            bottomSheet[0].setAllowNestedScroll(params.allowNestedScroll);
            bottomSheet[0].transitionFromRight(params.transitionFromLeft);
        }
        fragment.setParentDialog(bottomSheet[0]);
        bottomSheet[0].setOpenNoDelay(true);
        bottomSheet[0].show();

        return actionBarLayout;
    }

    public int getThemedColor(int key) {
        return Theme.getColor(key, getResourceProvider());
    }

    public Paint getThemedPaint(String paintKey) {
        Paint paint = getResourceProvider() != null ? getResourceProvider().getPaint(paintKey) : null;
        return paint != null ? paint : Theme.getThemePaint(paintKey);
    }

    public Drawable getThemedDrawable(String key) {
        return Theme.getThemeDrawable(key);
    }

    /**
     * @return If this fragment should have light status bar even if it's disabled in debug settings
     */
    public boolean hasForceLightStatusBar() {
        return false;
    }

    public int getNavigationBarColor() {
        int color = Theme.getColor(Theme.key_windowBackgroundGray, getResourceProvider());
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet.attachedToParent()) {
                    color = sheet.getNavigationBarColor(color);
                }
            }
        }
        return color;
    }

    // forkgram-classic: shim for upstream BottomSheet which queries this.
    // Classic fragments don't draw to the system bars edge-to-edge.
    public boolean isSupportEdgeToEdge() {
        return false;
    }

    // forkgram-classic: 12.9.2 replaced the boolean above with this enum and moved
    // upstream's readers to it; MainTabsActivity, PremiumPreviewFragment and
    // QrActivity override it. Classic keeps 12.1.1 inset handling, so nothing here
    // reads it. Deliberately NOT derived from isSupportEdgeToEdge() in either
    // direction: MainTabsActivity overrides only this one — and overrode neither
    // before the bump — so deriving would flip the boolean to true and change
    // classic's bottom-tabs layout.
    public EdgeToEdgeSupportMode getEdgeToEdgeSupportMode() {
        return EdgeToEdgeSupportMode.NONE;
    }

    // forkgram-classic: upstream DialogsActivity overrides this to opt out of
    // drawing into the gesture navigation strip. Default false matches the
    // classic look (system bar paints its own background).
    public boolean drawEdgeNavigationBar() {
        return false;
    }

    // forkgram-classic: upstream BaseFragment fires onInsets after window
    // insets are dispatched. Classic fragments handle insets via the
    // legacy keyboard-height tracker; provide an extension point so
    // subclass overrides resolve, but don't dispatch from here.
    private @Nullable BaseFragmentSimpleGlass simpleGlass;

    public BlurredBackgroundColorProvider getItemOptionsGlassColors() {
        return null;
    }

    protected int getSimpleGlassTopInset() {
        if (simpleActionBar != null && simpleActionBar.getOccupyStatusBar()) {
            return Math.max(mSystemInsets.top, AndroidUtilities.statusBarHeight);
        }
        return mSystemInsets.top;
    }

    protected int getSimpleGlassBackgroundColorKey() {
        return Theme.key_windowBackgroundGray;
    }

    protected BaseFragmentSimpleGlass getBaseSimpleGlass() {
        if (simpleGlass == null) {
            simpleGlass = new BaseFragmentSimpleGlass(glassEngine, () -> getThemedColor(getSimpleGlassBackgroundColorKey()));
        }
        return simpleGlass;
    }

    /**
     * A glass of the parent over this fragment, e.g. the tabs, on the capture of the simple glass: its area in the
     * coordinates of the fragment's view, null for none. Does nothing without the simple glass.
     */
    public void setParentGlass(@Nullable RectF position, @Nullable Runnable onCaptured) {
        if (simpleGlass != null) {
            glassEngine.setExternalCapturePosition(position);
            simpleGlass.setOnCaptured(onCaptured);
        }
    }

    private ViewGroup listViewForSimpleGlass;

    @Nullable
    protected RecyclerListView getListViewForSimpleGlass() {
        return null;
    }

    @Nullable
    protected SectionsScrollView getScrollViewForSimpleGlass() {
        return null;
    }


    protected boolean useFadeDrawableForActionBar() {
        return true;
    }

    public void onInsets(int left, int top, int right, int bottom) {
    }

    // forkgram-classic: upstream CallLogActivity wires this method
    // reference into ViewCompat.setOnApplyWindowInsetsListener. Provide
    // a default implementation that forwards to onInsets so subclasses
    // can rely on either entry point.
    public androidx.core.view.WindowInsetsCompat onInsetsInternal(android.view.View view, androidx.core.view.WindowInsetsCompat insets) {
        if (insets != null) {
            final Insets sys = useSimpleActionBar()
                    ? AndroidUtilities.getDefaultWindowInsets(insets, false)
                    : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            mSystemInsets = sys;
            if (listViewForSimpleGlass != null) {
                setSimpleActionBarListParams(listViewForSimpleGlass, sys.top, sys.bottom, 0);
            }
            if (navigationBarFadeView != null) {
                navigationBarFadeView.getLayoutParams().height = sys.bottom;
                navigationBarFadeView.setVisibility(sys.bottom >= AndroidUtilities.dp(40) ? View.VISIBLE : View.GONE);
            }
            onInsets(sys.left, sys.top, sys.right, sys.bottom);
        }
        return insets;
    }

    // forkgram-classic: upstream owns getBulletinLayoutContainer() (Bulletin's
    // anchor) and getBottomInset(). [classic] #68: anchor bulletins to the
    // fragment view's PARENT, the ActionBarLayout container, as upstream does.
    // The fragmentView itself broke twice: ChatActivity's
    // SizeNotifierFrameLayout lays unknown children below its own bottom edge
    // (y=2492..2660 in a 0..2361 container), putting the toast under the
    // navigation bar; and a ScrollView fragmentView (IntroActivity) threw
    // "ScrollView can host only one direct child". The parent is a plain
    // FrameLayout — the geometry Bulletin.Delegate offsets assume.
    public android.widget.FrameLayout getBulletinLayoutContainer() {
        return getLayoutContainer();
    }

    public int getBottomInset() {
        // [classic] #68: do NOT add the live navigation-bar inset here. Classic keeps the
        // ActionBarLayout container that hosts fragment views inset-fitted, so its bottom edge
        // already sits at the top of the navigation bar (measured: container 0..2361 on a
        // 2424px screen with a 63px gesture inset) -- unlike upstream, whose container extends
        // behind the bar and therefore has to add the inset back. Bulletin offsets are measured
        // from that container, so returning the inset here double-counts it and floats toasts a
        // nav-bar height above the input bar. Keep the dispatched value (0 in classic, since
        // USE_LEGACY_SYSTEM_INSETS is false).
        return AndroidUtilities.navigationBarHeight;
    }

    public void setNavigationBarColor(int color) {
        Activity activity = getParentActivity();
        if (activity instanceof LaunchActivity) {
            LaunchActivity launchActivity = (LaunchActivity) activity;
            launchActivity.setNavigationBarColor(color);
        } else {
            if (activity != null) {
                Window window = activity.getWindow();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window != null && window.getNavigationBarColor() != color) {
                    window.setNavigationBarColor(color);
                    final float brightness = AndroidUtilities.computePerceivedBrightness(color);
                    AndroidUtilities.setLightNavigationBar(window.getDecorView(), brightness >= 0.721f);
                }
            }
        }
        if (parentLayout != null) {
            parentLayout.setNavigationBarColor(color);
        }
    }

    public boolean isBeginToShow() {
        return fragmentBeginToShow;
    }

    private void setParentDialog(Dialog dialog) {
        parentDialog = dialog;
    }

    public Theme.ResourcesProvider getResourceProvider() {
        return resourceProvider;
    }

    protected boolean allowPresentFragment() {
        return true;
    }

    public boolean isRemovingFromStack() {
        return removingFromStack;
    }

    public void setRemovingFromStack(boolean b) {
        removingFromStack = b;
    }

    public boolean isLightStatusBar() {
        if (getLastStoryViewer() != null && getLastStoryViewer().isShown()) {
            return false;
        }
        if (hasForceLightStatusBar() && !Theme.getCurrentTheme().isDark()) {
            return true;
        }
        Theme.ResourcesProvider resourcesProvider = getResourceProvider();
        int color;
        int key = Theme.key_actionBarDefault;
        if (actionBar != null && actionBar.isActionModeShowed()
                || simpleActionBar != null && simpleActionBar.hasClassicSolidHeader()
                && simpleActionBar.isActionModeShowed()) {
            key = Theme.key_actionBarActionModeDefault;
        }
        if (resourcesProvider != null) {
            color = resourcesProvider.getColorOrDefault(key);
        } else {
            color = Theme.getColor(key, null, true);
        }
        return ColorUtils.calculateLuminance(color) > 0.7f;
    }

    public void drawOverlay(Canvas canvas, View parent) {

    }

    public void setPreviewOpenedProgress(float progress) {

    }

    public void setPreviewReplaceProgress(float progress) {

    }

    public boolean closeLastFragment() {
        return false;
    }

    public void setPreviewDelegate(PreviewDelegate previewDelegate) {
        this.previewDelegate = previewDelegate;
    }

    public void resetFragment() {
        if (isFinished) {
            clearViews();
            isFinished = false;
            finishing = false;
        }
    }

    public void setResourceProvider(Theme.ResourcesProvider resourceProvider) {
        this.resourceProvider = resourceProvider;
    }

    public void onFragmentClosed() {

    }

    public void attachSheets(ActionBarLayout.LayoutContainer parentLayout) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet != null && sheet.attachedToParent()) {
                    AndroidUtilities.removeFromParent(sheet.getWindowView());
                    parentLayout.addView(sheet.getWindowView());
                }
            }
        }
    }

    public void detachSheets() {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet != null && sheet.attachedToParent()) {
                    AndroidUtilities.removeFromParent(sheet.getWindowView());
                }
            }
        }
    }

    public boolean isStoryViewer(View child) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet instanceof StoryViewer && child == sheet.getWindowView()) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isBotView(View child) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet instanceof BotWebViewAttachedSheet && child == sheet.getWindowView()) {
                    return true;
                }
            }
        }
        return false;
    }

    public void setKeyboardHeightFromParent(int keyboardHeight) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet storyViewer = sheetsStack.get(i);
                if (storyViewer != null) {
                    storyViewer.setKeyboardHeightFromParent(keyboardHeight);
                }
            }
        }
    }

    public interface PreviewDelegate {
        void finishFragment();
    }

    // forkgram-classic: upstream FragmentContextView passes the account id;
    // classic 12.1.1 stores account separately. Accept and ignore.
    public StoryViewer getOrCreateStoryViewer(int account) {
        return getOrCreateStoryViewer();
    }

    public StoryViewer getOrCreateStoryViewer() {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = null;
        if (!sheetsStack.isEmpty() && sheetsStack.get(sheetsStack.size() - 1) instanceof StoryViewer) {
            storyViewer = (StoryViewer) sheetsStack.get(sheetsStack.size() - 1);
        }
        if (storyViewer == null) {
            storyViewer = new StoryViewer(this);
            if (parentLayout != null && parentLayout.isSheet()) {
                storyViewer.fromBottomSheet = true;
            }
            sheetsStack.add(storyViewer);
            updateSheetsVisibility();
        }
        return storyViewer;
    }

    public void removeSheet(BaseFragment.AttachedSheet sheet) {
        if (sheetsStack == null) return;
        sheetsStack.remove(sheet);
        updateSheetsVisibility();
    }

    public void addSheet(BaseFragment.AttachedSheet sheet) {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = getLastStoryViewer();
        if (storyViewer != null) {
            storyViewer.listenToAttachedSheet(sheet);
        }
        sheetsStack.add(sheet);
        updateSheetsVisibility();
    }

    public StoryViewer createOverlayStoryViewer() {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = new StoryViewer(this);
        if (parentLayout != null && parentLayout.isSheet()) {
            storyViewer.fromBottomSheet = true;
        }
        sheetsStack.add(storyViewer);
        updateSheetsVisibility();
        return storyViewer;
    }

    // forkgram-classic: Browser checks `fragment.getArticleViewer()` to decide
    // whether to route a URL into an open instant-view. Pinned 12.1.1 has no
    // such accessor — return null so Browser falls back to the system browser.
    public ArticleViewer getArticleViewer() {
        return null;
    }

    public ArticleViewer createArticleViewer(boolean forceRecreate) {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        if (!forceRecreate) {
            if (getLastSheet() instanceof ArticleViewer.Sheet && getLastSheet().isShown()) {
                return ((ArticleViewer.Sheet) getLastSheet()).getArticleViewer();
            }
            if (
                parentLayout instanceof ActionBarLayout &&
                ((ActionBarLayout) parentLayout).getSheetFragment(false) != null &&
                ((ActionBarLayout) parentLayout).getSheetFragment(false).getLastSheet() instanceof ArticleViewer.Sheet
            ) {
                ArticleViewer.Sheet lastSheet = (ArticleViewer.Sheet) ((ActionBarLayout) parentLayout).getSheetFragment(false).getLastSheet();
                if (lastSheet.isShown()) {
                    return lastSheet.getArticleViewer();
                }
            }
        }
        ArticleViewer articleViewer = ArticleViewer.makeSheet(this);
        addSheet(articleViewer.sheet);
        BottomSheetTabDialog.checkSheet(articleViewer.sheet);
        return articleViewer;
    }

    public void onBottomSheetCreated() {

    }

    public static class BottomSheetParams {
        public boolean transitionFromLeft;
        public boolean allowNestedScroll;
        public Runnable onDismiss;
        public Runnable onOpenAnimationFinished;
        public Runnable onPreFinished;
        public boolean occupyNavigationBar;
    }

    // forkgram-classic: keep the normal bulletin background and content clipping.
    public void setupBulletinGlass(org.telegram.ui.Components.Bulletin bulletin) {
    }

    public boolean clipsScrimUnderOccluders() {
        return false;
    }

    // forkgram-classic: 12.9 Bulletin stores its delegate on the fragment instead of a
    // static map; carry the pair on the pinned BaseFragment so Bulletin keeps working.
    private org.telegram.ui.Components.Bulletin.Delegate bulletinDelegate;

    public void setBulletinDelegate(org.telegram.ui.Components.Bulletin.Delegate bulletinDelegate) {
        this.bulletinDelegate = bulletinDelegate;
    }

    public org.telegram.ui.Components.Bulletin.Delegate getBulletinDelegate() {
        return bulletinDelegate;
    }

}