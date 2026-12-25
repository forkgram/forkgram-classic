/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.transition.TransitionManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.utils.PhotoUtilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.ImageUpdater;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.RadialProgressView;
import org.telegram.ui.LNavigation.NavigationExt;

import java.io.File;
import java.util.ArrayList;

public class ContactAddActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate, ImageUpdater.ImageUpdaterDelegate {

    private View doneButton;
    private EditTextBoldCursor firstNameField;
    private EditTextBoldCursor lastNameField;
    // [classic] #16: notes kept (wired into ProfileActivity edit-notes path) but rendered as a classic underlined field.
    private EditTextBoldCursor noteField;
    private BackupImageView avatarImage;
    private TextView nameTextView;
    private TextView onlineTextView;
    private TextView infoTextView;
    private CheckBoxCell checkBoxCell;
    private AvatarDrawable avatarDrawable;
    private Theme.ResourcesProvider resourcesProvider;
    private RadialProgressView avatarProgressView;
    private View avatarOverlay;
    private AnimatorSet avatarAnimation;

    private MessagesController.DialogPhotos dialogPhotos;

    private long user_id;
    private boolean addContact;
    private boolean focusNotes;
    private boolean needAddException;
    private String phone;

    private String firstNameFromCard;
    private String lastNameFromCard;

    private ContactAddActivityDelegate delegate;

    private final static int done_button = 1;
    private ImageUpdater imageUpdater;
    private TLRPC.FileLocation avatar;

    private final static int TYPE_SUGGEST = 1;
    private final static int TYPE_SET = 2;
    private int photoSelectedType;
    private int photoSelectedTypeFinal;
    private TLRPC.Photo prevAvatar;
    private BackupImageView oldAvatarView;
    TextCell oldPhotoCell;
    private TextCell suggestBirthday;

    private LinearLayout linearLayout;


    public interface ContactAddActivityDelegate {
        void didAddToContacts();
    }

    public ContactAddActivity(Bundle args) {
        super(args);
        imageUpdater = new ImageUpdater(true, ImageUpdater.FOR_TYPE_USER, true);
    }

    public ContactAddActivity(Bundle args, Theme.ResourcesProvider resourcesProvider) {
        super(args);
        this.resourcesProvider = resourcesProvider;
        imageUpdater = new ImageUpdater(true, ImageUpdater.FOR_TYPE_USER, true);
    }

    @Override
    public Theme.ResourcesProvider getResourceProvider() {
        return resourcesProvider;
    }

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().addObserver(this, NotificationCenter.dialogPhotosUpdate);
        getNotificationCenter().addObserver(this, NotificationCenter.userInfoDidLoad);
        user_id = getArguments().getLong("user_id", 0);
        phone = getArguments().getString("phone");
        firstNameFromCard = getArguments().getString("first_name_card");
        lastNameFromCard = getArguments().getString("last_name_card");
        addContact = getArguments().getBoolean("addContact", false);
        focusNotes = getArguments().getBoolean("focus_notes", false);
        needAddException = MessagesController.getNotificationsSettings(currentAccount).getBoolean("dialog_bar_exception" + user_id, false);
        TLGen_User user = null;
        if (user_id != 0) {
            user = getMessagesController().getUser(user_id);
        }
        if (imageUpdater != null) {
            imageUpdater.parentFragment = this;
            imageUpdater.setDelegate(this);
        }
        dialogPhotos = MessagesController.getInstance(currentAccount).getDialogPhotos(user_id);

        return user != null && super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogPhotosUpdate);
        getNotificationCenter().removeObserver(this, NotificationCenter.userInfoDidLoad);
        if (imageUpdater != null) {
            imageUpdater.clear();
        }
    }

    @Override
    public View createView(Context context) {
        actionBar.setItemsBackgroundColor(Theme.getColor(Theme.key_avatar_actionBarSelectorBlue, resourcesProvider), false);
        actionBar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider), false);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        if (addContact) {
            actionBar.setTitle(getString(R.string.NewContact));
        } else {
            actionBar.setTitle(getString(R.string.EditContact));
        }
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == done_button) {
                    if (firstNameField.getText().length() != 0) {
                        final TLGen_User user = getMessagesController().getUser(user_id);
                        final TLGen_UserFull userInfo = getMessagesController().getUserFull(user_id);
                        user.first_name = firstNameField.getText().toString();
                        user.last_name = lastNameField.getText().toString();
                        user.contact = true;
                        // [classic] #16: build the note from the classic underlined field.
                        final TLRPC.TL_textWithEntities note = getNoteTextWithEntities();
                        getMessagesController().putUser(user, false);
                        // [classic] #56: pass the note into the contacts.addContact request (flag 2) so it is
                        // saved on the server, like modern. The old 2-arg overload dropped the note, so it was
                        // only written to local MessagesStorage and got wiped on the next userFull reload from
                        // the server (and was skipped entirely while adding a contact, when userInfo is null) ->
                        // "edited note won't save". addContact(user, note, ...) both adds and updates the note.
                        getContactsController().addContact(user, note, checkBoxCell != null && checkBoxCell.isChecked());
                        SharedPreferences preferences = MessagesController.getNotificationsSettings(currentAccount);
                        preferences.edit().putInt("dialog_bar_vis3" + user_id, 3).commit();
                        getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME);
                        getNotificationCenter().postNotificationName(NotificationCenter.peerSettingsDidLoad, user_id);
                        if (userInfo != null) {
                            if (note != null && note.text.length() > 0) {
                                userInfo.flags2 |= TLObject.FLAG_22;
                                userInfo.note = note;
                            } else {
                                userInfo.flags2 &=~ TLObject.FLAG_22;
                                userInfo.note = null;
                            }
                            MessagesStorage.getInstance(currentAccount).updateUserInfo(userInfo, true);
                            getNotificationCenter().postNotificationName(NotificationCenter.userInfoDidLoad, userInfo.id, userInfo);
                        }
                        finishFragment();
                        if (delegate != null) {
                            delegate.didAddToContacts();
                        }
                    }
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        doneButton = menu.addItem(done_button, getString(R.string.Done).toUpperCase());

        // [classic] #16: restore the pre-12.0 plain white scroll layout (ref 11.9.5.0); the
        // redesign used a gray UniversalRecyclerView with card insets, EditTextCell fields and
        // extra suggest-birthday / in-form delete rows.
        fragmentView = new ScrollView(context);
        fragmentView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);
        ((ScrollView) fragmentView).addView(linearLayout, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        linearLayout.setOnTouchListener((v, event) -> true);

        FrameLayout frameLayout = new FrameLayout(context);
        linearLayout.addView(frameLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 24, 24, 0));

        avatarImage = new BackupImageView(context);
        avatarImage.setRoundRadius(AndroidUtilities.dp(30));
        frameLayout.addView(avatarImage, LayoutHelper.createFrame(60, 60, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP));

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0x55000000);

        avatarOverlay = new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                if (avatarImage != null && avatarImage.getImageReceiver().hasNotThumb()) {
                    paint.setAlpha((int) (0x55 * avatarImage.getImageReceiver().getCurrentAlpha()));
                    canvas.drawCircle(getMeasuredWidth() / 2.0f, getMeasuredHeight() / 2.0f, getMeasuredWidth() / 2.0f, paint);
                }
            }
        };
        frameLayout.addView(avatarOverlay, LayoutHelper.createFrame(60, 60, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP));

        avatarProgressView = new RadialProgressView(context);
        avatarProgressView.setSize(AndroidUtilities.dp(30));
        avatarProgressView.setProgressColor(0xffffffff);
        avatarProgressView.setNoProgress(false);
        frameLayout.addView(avatarProgressView, LayoutHelper.createFrame(60, 60, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP));

        showAvatarProgress(false, false);

        nameTextView = new TextView(context);
        nameTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        nameTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        nameTextView.setLines(1);
        nameTextView.setMaxLines(1);
        nameTextView.setSingleLine(true);
        nameTextView.setEllipsize(TextUtils.TruncateAt.END);
        nameTextView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        nameTextView.setTypeface(AndroidUtilities.bold());
        frameLayout.addView(nameTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, LocaleController.isRTL ? 0 : 80, 3, LocaleController.isRTL ? 80 : 0, 0));

        onlineTextView = new TextView(context);
        onlineTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText3, resourcesProvider));
        onlineTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        onlineTextView.setLines(1);
        onlineTextView.setMaxLines(1);
        onlineTextView.setSingleLine(true);
        onlineTextView.setEllipsize(TextUtils.TruncateAt.END);
        onlineTextView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        frameLayout.addView(onlineTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, LocaleController.isRTL ? 0 : 80, 32, LocaleController.isRTL ? 80 : 0, 0));

        firstNameField = new EditTextBoldCursor(context) {
            @Override
            protected Theme.ResourcesProvider getResourcesProvider() {
                return resourcesProvider;
            }
        };
        firstNameField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        firstNameField.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider));
        firstNameField.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        firstNameField.setBackgroundDrawable(null);
        firstNameField.setLineColors(getThemedColor(Theme.key_windowBackgroundWhiteInputField), getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated), getThemedColor(Theme.key_text_RedRegular));
        firstNameField.setMaxLines(1);
        firstNameField.setLines(1);
        firstNameField.setSingleLine(true);
        firstNameField.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        firstNameField.setInputType(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        firstNameField.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        firstNameField.setHint(LocaleController.getString(R.string.FirstName));
        firstNameField.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        firstNameField.setCursorSize(AndroidUtilities.dp(20));
        firstNameField.setCursorWidth(1.5f);
        linearLayout.addView(firstNameField, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 24, 24, 24, 0));
        firstNameField.setOnEditorActionListener((textView, i, keyEvent) -> {
            if (i == EditorInfo.IME_ACTION_NEXT) {
                lastNameField.requestFocus();
                lastNameField.setSelection(lastNameField.length());
                return true;
            }
            return false;
        });
        firstNameField.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            boolean focused;
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (!paused && !hasFocus && focused) {
                    FileLog.d("changed");
                }
                focused = hasFocus;
            }
        });
        firstNameField.setText(firstNameFromCard);

        lastNameField = new EditTextBoldCursor(context) {
            @Override
            protected Theme.ResourcesProvider getResourcesProvider() {
                return resourcesProvider;
            }
        };
        lastNameField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        lastNameField.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider));
        lastNameField.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        lastNameField.setBackgroundDrawable(null);
        lastNameField.setLineColors(getThemedColor(Theme.key_windowBackgroundWhiteInputField), getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated), getThemedColor(Theme.key_text_RedRegular));
        lastNameField.setMaxLines(1);
        lastNameField.setLines(1);
        lastNameField.setSingleLine(true);
        lastNameField.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        lastNameField.setInputType(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        lastNameField.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        lastNameField.setHint(LocaleController.getString(R.string.LastName));
        lastNameField.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        lastNameField.setCursorSize(AndroidUtilities.dp(20));
        lastNameField.setCursorWidth(1.5f);
        linearLayout.addView(lastNameField, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 24, 16, 24, 0));
        lastNameField.setOnEditorActionListener((textView, i, keyEvent) -> {
            if (i == EditorInfo.IME_ACTION_NEXT) {
                noteField.requestFocus();
                noteField.setSelection(noteField.length());
                return true;
            }
            return false;
        });
        lastNameField.setText(lastNameFromCard);

        // [classic] #16: notes field kept (ProfileActivity edit-notes path), styled as the classic underlined input.
        noteField = new EditTextBoldCursor(context) {
            @Override
            protected Theme.ResourcesProvider getResourcesProvider() {
                return resourcesProvider;
            }
        };
        noteField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        noteField.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider));
        noteField.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        noteField.setLinkTextColor(getThemedColor(Theme.key_chat_messageLinkIn));
        noteField.setBackgroundDrawable(null);
        noteField.setLineColors(getThemedColor(Theme.key_windowBackgroundWhiteInputField), getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated), getThemedColor(Theme.key_text_RedRegular));
        noteField.setMaxLines(4);
        // [classic] #16: align the "Add notes" placeholder with the name fields. The name fields sit in a
        // fixed dp(36) box, leaving a comfortable gap between their single line of text and the underline.
        // The note field is multi-line + WRAP_CONTENT (so it can still grow to 4 lines), which collapses
        // the box onto the text and drops the underline right under the placeholder (measured 9px gap vs
        // the name fields' ~25px). setMinHeight is ignored on this multi-line field, so instead extend the
        // bottom padding to recreate the name fields' below-text gap while keeping WRAP_CONTENT growth
        // (extra lines add height above this padding). setLineColors() above already applied the classic
        // search_dark insets; preserve left/top/right and only grow the bottom. TOP gravity anchors the
        // first line to the top of the box like the name fields' default-TOP single line.
        noteField.setPadding(noteField.getPaddingLeft(), noteField.getPaddingTop(), noteField.getPaddingRight(), noteField.getPaddingBottom() + AndroidUtilities.dp(8));
        noteField.setGravity(Gravity.TOP | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        noteField.setInputType(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        noteField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        noteField.setHint(LocaleController.getString(R.string.AddNotes));
        noteField.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        noteField.setCursorSize(AndroidUtilities.dp(20));
        noteField.setCursorWidth(1.5f);
        linearLayout.addView(noteField, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 16, 24, 0));
        noteField.setOnEditorActionListener((textView, i, keyEvent) -> {
            if (i == EditorInfo.IME_ACTION_DONE) {
                doneButton.performClick();
                return true;
            }
            return false;
        });

        TLGen_User user = getMessagesController().getUser(user_id);
        if (user != null && firstNameFromCard == null && lastNameFromCard == null) {
            if (user.phone == null) {
                if (phone != null) {
                    user.phone = PhoneFormat.stripExceptNumbers(phone);
                }
            }
            firstNameField.setText(user.first_name);
            firstNameField.setSelection(firstNameField.length());
            lastNameField.setText(user.last_name);
        }

        final TLGen_UserFull userFullForNote = getMessagesController().getUserFull(user_id);
        if (userFullForNote != null && userFullForNote.note != null) {
            noteField.setText(MessageObject.formatTextWithEntities(userFullForNote.note, false));
        }

        infoTextView = new TextView(context);
        infoTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText4));
        infoTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        infoTextView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        if (addContact) {
            if (!needAddException || TextUtils.isEmpty(getPhone())) {
                linearLayout.addView(infoTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 18, 24, 0));
            }

            if (needAddException) {
                checkBoxCell = new CheckBoxCell(getParentActivity(), 0);
                checkBoxCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
                CharSequence firstName = UserObject.getFirstName(user);
                firstName = Emoji.replaceEmoji(firstName, infoTextView.getPaint().getFontMetricsInt(), false);
                checkBoxCell.setText(AndroidUtilities.replaceCharSequence("%1$s", AndroidUtilities.replaceTags(LocaleController.getString(R.string.SharePhoneNumberWith)), firstName), "", true, false);
                checkBoxCell.setPadding(AndroidUtilities.dp(7), 0, AndroidUtilities.dp(7), 0);
                checkBoxCell.setOnClickListener(v -> checkBoxCell.setChecked(!checkBoxCell.isChecked(), true));
                linearLayout.addView(checkBoxCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
            }
        } else {
            TextCell suggestPhoto = new TextCell(context, resourcesProvider);
            suggestPhoto.setTextAndIcon(LocaleController.formatString("SuggestUserPhoto", R.string.SuggestUserPhoto, user.first_name), R.drawable.msg_addphoto, true);
            suggestPhoto.setBackgroundDrawable(Theme.getSelectorDrawable(false));
            suggestPhoto.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueButton);
            RLottieDrawable suggestDrawable = new RLottieDrawable(R.raw.photo_suggest_icon, AndroidUtilities.dp(50), AndroidUtilities.dp(50), false, null);
            suggestPhoto.imageView.setTranslationX(-AndroidUtilities.dp(8));
            suggestPhoto.imageView.setAnimation(suggestDrawable);
            suggestPhoto.setOnClickListener(v -> {
                photoSelectedType = TYPE_SUGGEST;
                imageUpdater.setUser(user);
                TLRPC.FileLocation avatar = (user == null || user.photo == null) ? null : user.photo.photo_small;
                imageUpdater.openMenu(avatar != null, () -> {

                }, dialogInterface -> {
                    if (!imageUpdater.isUploadingImage()) {
                        suggestDrawable.setCustomEndFrame(85);
                        suggestPhoto.imageView.playAnimation();
                    } else {
                        suggestDrawable.setCurrentFrame(0, false);
                    }

                }, ImageUpdater.TYPE_SUGGEST_PHOTO_FOR_USER);
                suggestDrawable.setCurrentFrame(0);
                suggestDrawable.setCustomEndFrame(43);
                suggestPhoto.imageView.playAnimation();
            });
            suggestBirthday = new TextCell(context, resourcesProvider);
            suggestBirthday.setTextAndIcon(LocaleController.formatString(R.string.UserSuggestBirthday), R.drawable.menu_birthday, false);
            suggestBirthday.setBackground(Theme.getSelectorDrawable(false, resourcesProvider));
            suggestBirthday.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueButton);
            suggestBirthday.setNeedDivider(true);
            suggestBirthday.setOnClickListener(v -> {
                showDialog(AlertsCreator.createBirthdayPickerDialog(
                    getContext(),
                    formatString(R.string.UserSuggestBirthdayTitle, UserObject.getForcedFirstName(user)),
                    getString(R.string.UserSuggestBirthdayButton),
                    null,
                    birthday -> {
                        final TLMethod_users_suggestBirthday req = new TLMethod_users_suggestBirthday();
                        req.id = getMessagesController().getInputUser(user_id);
                        req.birthday = birthday;
                        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                            presentFragment(ChatActivity.of(user_id), true);
                        }));
                    },
                    null,
                    false, false, resourcesProvider
                ).create());
            });
            linearLayout.addView(suggestBirthday, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            updateBirthdaySuggestion();
            linearLayout.addView(suggestPhoto, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 18, 0, 0));

            TextCell setAvatarCell = new TextCell(context, resourcesProvider);
            setAvatarCell.setTextAndIcon(LocaleController.formatString("UserSetPhoto", R.string.UserSetPhoto, user.first_name), R.drawable.msg_addphoto, false);
            setAvatarCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
            setAvatarCell.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueButton);
            RLottieDrawable cameraDrawable = new RLottieDrawable(R.raw.camera_outline, AndroidUtilities.dp(50), AndroidUtilities.dp(50), false, null);
            setAvatarCell.imageView.setTranslationX(-AndroidUtilities.dp(8));
            setAvatarCell.imageView.setAnimation(cameraDrawable);
            setAvatarCell.setOnClickListener(v -> {
                photoSelectedType = TYPE_SET;
                imageUpdater.setUser(user);
                TLRPC.FileLocation avatar = (user == null || user.photo == null) ? null : user.photo.photo_small;
                imageUpdater.openMenu(avatar != null, () -> {

                }, dialogInterface -> {
                    if (!imageUpdater.isUploadingImage()) {
                        cameraDrawable.setCustomEndFrame(86);
                        setAvatarCell.imageView.playAnimation();
                    } else {
                        cameraDrawable.setCurrentFrame(0, false);
                    }
                }, ImageUpdater.TYPE_SET_PHOTO_FOR_USER);
                cameraDrawable.setCurrentFrame(0);
                cameraDrawable.setCustomEndFrame(43);
                setAvatarCell.imageView.playAnimation();
            });

            linearLayout.addView(setAvatarCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0, 0));

            oldAvatarView = new BackupImageView(context);
            oldPhotoCell = new TextCell(context, resourcesProvider) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                    oldAvatarView.measure(MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(30), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(30), MeasureSpec.EXACTLY));
                    oldAvatarView.setRoundRadius(AndroidUtilities.dp(30));
                }

                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                    super.onLayout(changed, left, top, right, bottom);
                    int l = AndroidUtilities.dp(21);
                    int t =  (getMeasuredHeight() - oldAvatarView.getMeasuredHeight()) / 2;
                    oldAvatarView.layout(l, t, l + oldAvatarView.getMeasuredWidth(), t + oldAvatarView.getMeasuredHeight());
                }
            };

            if (avatarDrawable == null) {
                avatarDrawable = new AvatarDrawable(user);
            }
            oldAvatarView.setForUserOrChat(user.photo, avatarDrawable);
            oldPhotoCell.addView(oldAvatarView, LayoutHelper.createFrame(30, 30, Gravity.CENTER_VERTICAL, 21, 0, 21, 0));
            oldPhotoCell.setText(LocaleController.getString(R.string.ResetToOriginalPhoto), false);
            oldPhotoCell.getImageView().setVisibility(View.VISIBLE);
            oldPhotoCell.setBackgroundDrawable(Theme.getSelectorDrawable(false));
            oldPhotoCell.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueButton);
            oldPhotoCell.setOnClickListener(v -> {
                AlertsCreator.createSimpleAlert(context,
                        LocaleController.getString(R.string.ResetToOriginalPhotoTitle),
                        LocaleController.formatString("ResetToOriginalPhotoMessage", R.string.ResetToOriginalPhotoMessage, user.first_name),
                        LocaleController.getString(R.string.Reset), () -> {
                            avatar = null;
                            sendPhotoChangedRequest(null, null,null, null, null, 0, TYPE_SET);

                            TLGen_User user1 = getMessagesController().getUser(user_id);
                            user1.photo.personal = false;
                            TLGen_UserFull fullUser = MessagesController.getInstance(currentAccount).getUserFull(user_id);
                            if (fullUser != null) {
                                fullUser.personal_photo = null;
                                fullUser.flags &= ~2097152;
                                getMessagesStorage().updateUserInfo(fullUser, true);
                            }
                            if (prevAvatar != null) {
                                user1.photo.photo_id = prevAvatar.id;
                                ArrayList<TLRPC.PhotoSize> sizes = prevAvatar.sizes;
                                TLRPC.PhotoSize smallSize2 = FileLoader.getClosestPhotoSizeWithSize(sizes, 100);
                                TLRPC.PhotoSize bigSize2 = FileLoader.getClosestPhotoSizeWithSize(sizes, 1000);

                                if (smallSize2 != null) {
                                    user1.photo.photo_small = smallSize2.location;
                                }
                                if (bigSize2 != null) {
                                    user1.photo.photo_big = bigSize2.location;
                                }
                            } else {
                                user1.photo = null;
                                user1.flags &= ~32;
                            }
                            ArrayList<TLGen_User> users = new ArrayList<>();
                            users.add(user);
                            getMessagesStorage().putUsersAndChats(users, null, false, true);
                            updateCustomPhotoInfo();
                            getNotificationCenter().postNotificationName(NotificationCenter.reloadDialogPhotos);
                            getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_AVATAR);
                        }, resourcesProvider).show();
            });

            linearLayout.addView(oldPhotoCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0, 0));

            TextCell deleteContact = new TextCell(context, resourcesProvider);
            deleteContact.setText(getString(R.string.DeleteContact), false);
            deleteContact.setColors(Theme.key_text_RedRegular, Theme.key_text_RedRegular);
            deleteContact.setBackground(Theme.getSelectorDrawable(false, resourcesProvider));
            deleteContact.setOnClickListener(v -> {
                final TLGen_User contact = getMessagesController().getUser(user_id);
                if (contact == null || getParentActivity() == null) {
                    return;
                }
                new AlertDialog.Builder(getParentActivity(), resourcesProvider)
                    .setTitle(getString(R.string.DeleteContact))
                    .setMessage(getString(R.string.AreYouSureDeleteContact))
                    .setPositiveButton(getString(R.string.Delete), (dialogInterface, i) -> {
                        final ArrayList<TLGen_User> contacts = new ArrayList<>();
                        contacts.add(contact);
                        getContactsController().deleteContact(contacts, true);
                        contact.contact = false;
                        finishFragment();
                    })
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .makeRed(DialogInterface.BUTTON_POSITIVE)
                    .show();
            });
            linearLayout.addView(deleteContact, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));


//            getMessagesController().loadDialogPhotos(user_id, 2, 0, true, getClassGuid(), null);
            TLGen_UserFull userFull = getMessagesController().getUserFull(user_id);
            if (userFull != null) {
                prevAvatar = userFull.profile_photo;
                if (prevAvatar == null) {
                    prevAvatar = userFull.fallback_photo;
                }
            }

            updateCustomPhotoInfo();
        }

        if (focusNotes) {
            AndroidUtilities.runOnUIThread(() -> {
                noteField.requestFocus();
                AndroidUtilities.showKeyboard(noteField);
            }, 200);
        }

        return fragmentView;
    }

    // [classic] #16: replicate EditTextCell.getTextWithEntities for the classic underlined notes field.
    private TLRPC.TL_textWithEntities getNoteTextWithEntities() {
        final TLRPC.TL_textWithEntities text = new TLRPC.TL_textWithEntities();
        final CharSequence[] message = new CharSequence[]{ noteField.getText() };
        text.entities = MediaDataController.getInstance(currentAccount).getEntities(message, true);
        text.text = message[0].toString();
        return text;
    }

    private void showAvatarProgress(boolean show, boolean animated) {
        if (avatarProgressView == null) {
            return;
        }
        if (avatarAnimation != null) {
            avatarAnimation.cancel();
            avatarAnimation = null;
        }
        if (animated) {
            avatarAnimation = new AnimatorSet();
            if (show) {
                avatarProgressView.setVisibility(View.VISIBLE);
                avatarOverlay.setVisibility(View.VISIBLE);
                avatarAnimation.playTogether(
                    ObjectAnimator.ofFloat(avatarProgressView, View.ALPHA, 1.0f),
                    ObjectAnimator.ofFloat(avatarOverlay, View.ALPHA, 1.0f)
                );
            } else {
                avatarAnimation.playTogether(
                    ObjectAnimator.ofFloat(avatarProgressView, View.ALPHA, 0.0f),
                    ObjectAnimator.ofFloat(avatarOverlay, View.ALPHA, 0.0f)
                );
            }
            avatarAnimation.setDuration(180);
            avatarAnimation.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (avatarAnimation == null || avatarProgressView == null) {
                        return;
                    }
                    if (!show) {
                        avatarProgressView.setVisibility(View.INVISIBLE);
                        avatarOverlay.setVisibility(View.INVISIBLE);
                    }
                    avatarAnimation = null;
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    avatarAnimation = null;
                }
            });
            avatarAnimation.start();
        } else {
            if (show) {
                avatarProgressView.setAlpha(1.0f);
                avatarProgressView.setVisibility(View.VISIBLE);
                avatarOverlay.setAlpha(1.0f);
                avatarOverlay.setVisibility(View.VISIBLE);
            } else {
                avatarProgressView.setAlpha(0.0f);
                avatarProgressView.setVisibility(View.INVISIBLE);
                avatarOverlay.setAlpha(0.0f);
                avatarOverlay.setVisibility(View.INVISIBLE);
            }
        }
    }

    public void setDelegate(ContactAddActivityDelegate contactAddActivityDelegate) {
        delegate = contactAddActivityDelegate;
    }

    private void updateAvatarLayout() {
        if (nameTextView == null) {
            return;
        }
        TLGen_User user = getMessagesController().getUser(user_id);
        if (user == null) {
            return;
        }
        if (TextUtils.isEmpty(getPhone())) {
            nameTextView.setText(LocaleController.getString(R.string.MobileHidden));
            CharSequence firstName = UserObject.getFirstName(user);
            firstName = Emoji.replaceEmoji(firstName, infoTextView.getPaint().getFontMetricsInt(), false);
            infoTextView.setText(AndroidUtilities.replaceCharSequence("%1$s", AndroidUtilities.replaceTags(LocaleController.getString(R.string.MobileHiddenExceptionInfo)), firstName));
        } else {
            nameTextView.setText(PhoneFormat.getInstance().format("+" + getPhone()));
            if (needAddException) {
                infoTextView.setText(AndroidUtilities.replaceTags(LocaleController.formatString("MobileVisibleInfo", R.string.MobileVisibleInfo, UserObject.getFirstName(user))));
            }
        }
        onlineTextView.setText(LocaleController.formatUserStatus(currentAccount, user));
        if (avatar == null) {
            avatarImage.setForUserOrChat(user, avatarDrawable = new AvatarDrawable(user));
        }
    }

    private String getPhone() {
        TLGen_User user = getMessagesController().getUser(user_id);
        return user != null && !TextUtils.isEmpty(user.phone) ? user.phone : phone;
    }

    private void updateBirthdaySuggestion() {
        if (suggestBirthday == null) return;
        final TLGen_UserFull full = getMessagesController().getUserFull(user_id);
        suggestBirthday.setVisibility(full != null && full.birthday == null ? View.VISIBLE : View.GONE);
    }

    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.userInfoDidLoad) {
            if ((long) args[0] == user_id) updateBirthdaySuggestion();
        } else if (id == NotificationCenter.updateInterfaces) {
            int mask = (Integer) args[0];
            if ((mask & MessagesController.UPDATE_MASK_AVATAR) != 0 || (mask & MessagesController.UPDATE_MASK_STATUS) != 0) {
                updateAvatarLayout();
            }
        } else if (id == NotificationCenter.dialogPhotosUpdate) {
            MessagesController.DialogPhotos dialogPhotos = (MessagesController.DialogPhotos) args[0];
            if (dialogPhotos == this.dialogPhotos) {
                ArrayList<TLRPC.Photo> photos = new ArrayList<>(dialogPhotos.photos);
                for (int i = 0; i < photos.size(); i++) {
                    if (photos.get(i) == null) {
                        photos.remove(i);
                        i--;
                    }
                }
                for (int i = 0; i < photos.size(); ++i) {
                    prevAvatar = photos.get(i);
                    updateCustomPhotoInfo();
                    break;
                }
            }
        }
    }

    private void updateCustomPhotoInfo() {
        if (addContact) {
            return;
        }
        TLGen_User user = getMessagesController().getUser(user_id);
        if (fragmentBeginToShow) {
            TransitionManager.beginDelayedTransition(linearLayout);
        }
        if (user.photo != null && user.photo.personal) {
            oldPhotoCell.setVisibility(View.VISIBLE);
            if (prevAvatar != null) {
                TLRPC.PhotoSize photoSize = FileLoader.getClosestPhotoSizeWithSize(prevAvatar.sizes, 1000);
                ImageLocation location = ImageLocation.getForPhoto(photoSize, prevAvatar);
                oldAvatarView.setImage(location, "50_50", avatarDrawable, null);
            }
        } else {
            oldPhotoCell.setVisibility(View.GONE);
        }
        if (avatarDrawable == null) {
            avatarDrawable = new AvatarDrawable(user);
        }
        if (avatar == null) {
            avatarImage.setForUserOrChat(user, avatarDrawable);
        } else {
            avatarImage.setImage(ImageLocation.getForLocal(avatar), "50_50", avatarDrawable, getMessagesController().getUser(user_id));
        }
    }

    boolean paused;
    @Override
    public void onPause() {
        super.onPause();
        paused = true;
        imageUpdater.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateAvatarLayout();
        imageUpdater.onResume();
    }


    MessageObject suggestPhotoMessageFinal;

    @Override
    public boolean canFinishFragment() {
        return photoSelectedTypeFinal != TYPE_SUGGEST;
    }

    @Override
    public void didUploadPhoto(TLGen_InputFile photo, TLGen_InputFile video, double videoStartTimestamp, String videoPath, TLRPC.PhotoSize bigSize, TLRPC.PhotoSize smallSize, boolean isVideo, TLRPC.VideoSize emojiMarkup) {
        AndroidUtilities.runOnUIThread(() -> {
            if (imageUpdater.isCanceled()) {
                return;
            }
            if (photoSelectedTypeFinal == TYPE_SET) {
                avatar = smallSize.location;
            } else {
                if (photoSelectedTypeFinal == TYPE_SUGGEST) {
                    NavigationExt.backToFragment(ContactAddActivity.this, fragment -> {
                        if (fragment instanceof ChatActivity) {
                            ChatActivity chatActivity = (ChatActivity) fragment;
                            if (chatActivity.getDialogId() == user_id && chatActivity.getChatMode() == 0) {
                                chatActivity.scrollToLastMessage(true, false);
                                return true;
                            }
                        }
                        return false;
                    });
                }
            }
            if (photo != null || video != null) {
                TLGen_User user = getMessagesController().getUser(user_id);
                if (suggestPhotoMessageFinal == null && user != null) {
                    PhotoUtilities.applyPhotoToUser(smallSize, bigSize, video != null, user, true);
                    ArrayList<TLGen_User> users = new ArrayList<>();
                    users.add(user);
                    getMessagesStorage().putUsersAndChats(users, null, false, true);
                    getNotificationCenter().postNotificationName(NotificationCenter.reloadDialogPhotos);
                    getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_AVATAR);
                }
                sendPhotoChangedRequest(avatar, bigSize.location, photo, video, emojiMarkup, videoStartTimestamp, photoSelectedTypeFinal);
                showAvatarProgress(false, true);
            } else {
                avatarImage.setImage(ImageLocation.getForLocal(avatar), "50_50", avatarDrawable, getMessagesController().getUser(user_id));
                if (photoSelectedTypeFinal == TYPE_SET) {
                    showAvatarProgress(true, false);
                } else {
                    createServiceMessageLocal(smallSize, bigSize, isVideo);
                }
            }
            updateCustomPhotoInfo();
        });
    }

    @Override
    public void didUploadFailed() {
        AndroidUtilities.runOnUIThread(() -> {
            ImageUpdater.ImageUpdaterDelegate.super.didUploadFailed();
            if (suggestPhotoMessageFinal != null) {
                ArrayList<Integer> ids = new ArrayList<>();
                ids.add(suggestPhotoMessageFinal.getId());
                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.messagesDeleted, ids, 0L, false);
            }
        });
    }

    private void createServiceMessageLocal(TLRPC.PhotoSize smallSize, TLRPC.PhotoSize bigSize, boolean video) {

        TLRPC.TL_messageService message = new TLRPC.TL_messageService();
        message.random_id = SendMessagesHelper.getInstance(currentAccount).getNextRandomId();
        message.dialog_id = user_id;
        message.unread = true;
        message.out = true;
        message.local_id = message.id = getUserConfig().getNewMessageId();
        message.from_id = new TLGen_Peer_peerUser();
        message.from_id.user_id = getUserConfig().getClientUserId();
        message.flags |= 256;
        message.peer_id = new TLGen_Peer_peerUser();
        message.peer_id.user_id = user_id;
        message.date = getConnectionsManager().getCurrentTime();
        TLGen_MessageAction_messageActionSuggestProfilePhoto suggestProfilePhoto = new TLGen_MessageAction_messageActionSuggestProfilePhoto();
        message.action = suggestProfilePhoto;
        suggestProfilePhoto.photo = new TLRPC.TL_photo();
        suggestProfilePhoto.photo.sizes.add(smallSize);
        suggestProfilePhoto.photo.sizes.add(bigSize);

        suggestProfilePhoto.video = video;
        suggestProfilePhoto.photo.file_reference = new byte[0];

        ArrayList<MessageObject> objArr = new ArrayList<>();
        objArr.add(suggestPhotoMessageFinal = new MessageObject(currentAccount, message, false, false));
        ArrayList<TLRPC.Message> arr = new ArrayList<>();
        arr.add(message);
      //  MessagesStorage.getInstance(currentAccount).putMessages(arr, false, true, false, 0, false, 0);
        MessagesController.getInstance(currentAccount).updateInterfaceWithMessages(user_id, objArr, 0);


        getMessagesController().photoSuggestion.put(message.local_id, imageUpdater);
    }

    private void sendPhotoChangedRequest(TLRPC.FileLocation avatar, TLRPC.FileLocation bigAvatar, TLGen_InputFile photo, TLGen_InputFile video, TLRPC.VideoSize emojiMarkup, double videoStartTimestamp, int photoSelectedTypeFinal) {
        TLMethod_photos_uploadContactProfilePhoto req = new TLMethod_photos_uploadContactProfilePhoto();
        req.user_id = getMessagesController().getInputUser(user_id);

        if (photo != null) {
            req.file = photo;
            req.flags |= 1;
        }
        if (video != null) {
            req.video = video;
            req.flags |= 2;
            req.video_start_ts = videoStartTimestamp;
            req.flags |= 4;
        }
        if (emojiMarkup != null) {
            req.flags |= 32;
            req.video_emoji_markup = emojiMarkup;
        }
        if (photoSelectedTypeFinal == TYPE_SUGGEST) {
            req.suggest = true;
            req.flags |= 8;
        } else {
            req.save = true;
            req.flags |= 16;
        }
        getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (suggestPhotoMessageFinal != null) {
                return;
            }
            if (avatar == null && video == null) {
                return;
            }
            if (response != null) {
                TLGen_photos_Photo photo2 = (TLGen_photos_Photo) response;
                ArrayList<TLRPC.PhotoSize> sizes = photo2.photo.sizes;

                TLGen_User user = getMessagesController().getUser(user_id);
                TLGen_UserFull fullUser = MessagesController.getInstance(currentAccount).getUserFull(user_id);
                if (fullUser != null) {
                    fullUser.personal_photo = photo2.photo;
                    fullUser.flags |= 2097152;
                    getMessagesStorage().updateUserInfo(fullUser, true);
                }
                if (user != null) {
                    TLRPC.PhotoSize smallSize2 = FileLoader.getClosestPhotoSizeWithSize(sizes, 100);
                    TLRPC.PhotoSize bigSize2 = FileLoader.getClosestPhotoSizeWithSize(sizes, 1000);
                    if (smallSize2 != null && avatar != null) {
                        File destFile = FileLoader.getInstance(currentAccount).getPathToAttach(smallSize2, true);
                        File src = FileLoader.getInstance(currentAccount).getPathToAttach(avatar, true);
                        src.renameTo(destFile);
                        String oldKey = avatar.volume_id + "_" + avatar.local_id + "@50_50";
                        String newKey = smallSize2.location.volume_id + "_" + smallSize2.location.local_id + "@50_50";
                        ImageLoader.getInstance().replaceImageInCache(oldKey, newKey, ImageLocation.getForUser(currentAccount, user, ImageLocation.TYPE_SMALL), false);
                    }

                    if (bigSize2 != null && bigAvatar != null) {
                        File destFile = FileLoader.getInstance(currentAccount).getPathToAttach(bigSize2, true);
                        File src = FileLoader.getInstance(currentAccount).getPathToAttach(bigAvatar, true);
                        src.renameTo(destFile);
                    }
                    PhotoUtilities.applyPhotoToUser(photo2.photo, user, true);
                    ArrayList<TLGen_User> users = new ArrayList<>();
                    users.add(user);
                    getMessagesStorage().putUsersAndChats(users, null, false, true);
                    getMessagesController().getDialogPhotos(user_id).addPhotoAtStart(photo2.photo);

                    getNotificationCenter().postNotificationName(NotificationCenter.reloadDialogPhotos);
                    getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_AVATAR);
                    if (getParentActivity() != null) {
                        if (photoSelectedTypeFinal == TYPE_SET) {
                            BulletinFactory.of(this).createUsersBulletin(users, AndroidUtilities.replaceTags(formatString("UserCustomPhotoSeted", R.string.UserCustomPhotoSeted, user.first_name))).show();
                        } else {
                            BulletinFactory.of(this).createUsersBulletin(users, AndroidUtilities.replaceTags(formatString("UserCustomPhotoSeted", R.string.UserCustomPhotoSeted, user.first_name))).show();
                        }
                    }
                }
                this.avatar = null;
                updateCustomPhotoInfo();
            }
        }));
    }

    @Override
    public String getInitialSearchString() {
        return ImageUpdater.ImageUpdaterDelegate.super.getInitialSearchString();
    }

    @Override
    public void onUploadProgressChanged(float progress) {
        if (avatarProgressView == null) {
            return;
        }
        avatarProgressView.setProgress(progress);
    }

    @Override
    public void didStartUpload(boolean fromAvatarConstructor, boolean isVideo) {
        if (avatarProgressView == null) {
            return;
        }
        photoSelectedTypeFinal = photoSelectedType;
        avatarProgressView.setProgress(0.0f);
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> themeDescriptions = new ArrayList<>();
        ThemeDescription.ThemeDescriptionDelegate cellDelegate = () -> {
            if (avatarImage != null) {
                TLGen_User user = getMessagesController().getUser(user_id);
                if (user == null) {
                    return;
                }
                avatarDrawable.setInfo(currentAccount, user);
                avatarImage.invalidate();
            }
        };

        themeDescriptions.add(new ThemeDescription(fragmentView, ThemeDescription.FLAG_BACKGROUND, null, null, null, null, Theme.key_windowBackgroundWhite));

        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_BACKGROUND, null, null, null, null, Theme.key_actionBarDefault));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_ITEMSCOLOR, null, null, null, null, Theme.key_actionBarDefaultIcon));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_TITLECOLOR, null, null, null, null, Theme.key_actionBarDefaultTitle));
        themeDescriptions.add(new ThemeDescription(actionBar, ThemeDescription.FLAG_AB_SELECTORCOLOR, null, null, null, null, Theme.key_actionBarDefaultSelector));

        themeDescriptions.add(new ThemeDescription(nameTextView, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteBlackText));
        themeDescriptions.add(new ThemeDescription(onlineTextView, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteGrayText3));

        themeDescriptions.add(new ThemeDescription(firstNameField, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteBlackText));
        themeDescriptions.add(new ThemeDescription(firstNameField, ThemeDescription.FLAG_HINTTEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteHintText));
        themeDescriptions.add(new ThemeDescription(firstNameField, ThemeDescription.FLAG_BACKGROUNDFILTER, null, null, null, null, Theme.key_windowBackgroundWhiteInputField));
        themeDescriptions.add(new ThemeDescription(firstNameField, ThemeDescription.FLAG_BACKGROUNDFILTER | ThemeDescription.FLAG_DRAWABLESELECTEDSTATE, null, null, null, null, Theme.key_windowBackgroundWhiteInputFieldActivated));
        themeDescriptions.add(new ThemeDescription(lastNameField, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteBlackText));
        themeDescriptions.add(new ThemeDescription(lastNameField, ThemeDescription.FLAG_HINTTEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteHintText));
        themeDescriptions.add(new ThemeDescription(lastNameField, ThemeDescription.FLAG_BACKGROUNDFILTER, null, null, null, null, Theme.key_windowBackgroundWhiteInputField));
        themeDescriptions.add(new ThemeDescription(lastNameField, ThemeDescription.FLAG_BACKGROUNDFILTER | ThemeDescription.FLAG_DRAWABLESELECTEDSTATE, null, null, null, null, Theme.key_windowBackgroundWhiteInputFieldActivated));

        themeDescriptions.add(new ThemeDescription(infoTextView, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_windowBackgroundWhiteGrayText4));

        themeDescriptions.add(new ThemeDescription(null, 0, null, null, Theme.avatarDrawables, cellDelegate, Theme.key_avatar_text));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundRed));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundOrange));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundViolet));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundGreen));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundCyan));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundBlue));
        themeDescriptions.add(new ThemeDescription(null, 0, null, null, null, cellDelegate, Theme.key_avatar_backgroundPink));

        return themeDescriptions;
    }

    public static class PhotoSuggestion {

        TLRPC.FileLocation smallLocation;
        TLRPC.FileLocation bigLocation;

        public PhotoSuggestion(TLRPC.FileLocation smallLocation, TLRPC.FileLocation bigLocation) {
            this.smallLocation = smallLocation;
            this.bigLocation = bigLocation;
        }
    }
}
