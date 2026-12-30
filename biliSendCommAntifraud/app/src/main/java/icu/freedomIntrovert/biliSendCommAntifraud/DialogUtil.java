package icu.freedomIntrovert.biliSendCommAntifraud;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.content.res.Resources;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewParent;
import android.widget.EditText;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.theme.MaterialComponentsViewInflater;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.view.ProgressBarDialog;

/** 所有弹窗都由这里创建，样式统一为 Material 3 */
public class DialogUtil {

    /** 创建弹窗。弹窗里的自定义布局用 {@link #inflate} 加载，样式才一致 */
    public static MaterialAlertDialogBuilder builder(Context context) {
        return new MaterialAlertDialogBuilder(themed(context));
    }

    public static View inflate(Context context, @LayoutRes int layout) {
        return View.inflate(themed(context), layout, null);
    }

    /** 页面仍是 AppCompat 主题，弹窗单独套用 Material 3 主题 */
    public static Context themed(Context context) {
        return context instanceof ThemedContext ? context : new ThemedContext(context);
    }

    /** 任务结束时页面可能已经关闭，这时再弹窗会崩溃 */
    public static boolean canShow(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return !((Activity) context).isFinishing() && !((Activity) context).isDestroyed();
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return true;
    }

    public static Dialog dialogMessage(Context context, String title, String message) {
        return dialogMessage(context, title, message, null);
    }

    public static Dialog dialogMessage(Context context, @Nullable String title, String message, @Nullable DialogInterface.OnDismissListener onClose) {
        return builder(context)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("关闭", null)
                .setOnDismissListener(onClose)
                .show();
    }

    public static void dialogError(Context context, Throwable th) {
        dialogError(context,th,null);
    }

    public static void dialogError(Context context, Throwable th, DialogInterface.OnDismissListener listener) {
        if (th instanceof BiliBiliApiException) {
            dialogMessage(context, "API错误", th.getMessage(),listener);
        } else if (th instanceof IOException) {
            dialogMessage(context, "网络错误", th.toString(),listener);
        } else {
            dialogMessage(context, "发生错误", th.toString(),listener);
        }
    }

    /** 显示没有具体进度的等待框 */
    public static ProgressBarDialog showProgress(Context context, String message, boolean cancelable) {
        return new ProgressBarDialog.Builder(context)
                .setMessage(message)
                .setIndeterminate(true)
                .setCancelable(cancelable)
                .show();
    }

    /** 在输入框下方显示错误，修改内容后消失 */
    public static void showInputError(EditText editText, String message) {
        TextInputLayout layout = inputLayout(editText);
        layout.setError(message);
        editText.requestFocus();
        if (layout.getTag() == null) {
            TextWatcher watcher = new ErrorCleaner(layout);
            layout.setTag(watcher);
            editText.addTextChangedListener(watcher);
        }
    }

    public static TextInputLayout inputLayout(EditText editText) {
        ViewParent parent = editText.getParent();
        while (!(parent instanceof TextInputLayout)) {
            parent = parent.getParent();
        }
        return (TextInputLayout) parent;
    }

    private static class ErrorCleaner implements TextWatcher {
        private final TextInputLayout layout;

        ErrorCleaner(TextInputLayout layout) {
            this.layout = layout;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
            layout.setError(null);
        }
    }

    /** 把布局里的 Button、CheckedTextView 等创建成 Material 控件 */
    private static class MaterialViewFactory implements LayoutInflater.Factory2 {
        private final MaterialComponentsViewInflater viewInflater = new MaterialComponentsViewInflater();

        @Override
        public View onCreateView(View parent, @NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
            return viewInflater.createView(parent, name, context, attrs, false, false, true, false);
        }

        @Override
        public View onCreateView(@NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
            return onCreateView(null, name, context, attrs);
        }
    }

    private static class ThemedContext extends ContextThemeWrapper {
        private LayoutInflater inflater;

        ThemedContext(Context base) {
            super(base, newTheme(base));
        }

        private static Resources.Theme newTheme(Context base) {
            Resources.Theme theme = base.getResources().newTheme();
            theme.applyStyle(R.style.Theme_Dialogs, true);
            return theme;
        }

        @Override
        public Object getSystemService(String name) {
            if (!LAYOUT_INFLATER_SERVICE.equals(name)) {
                return super.getSystemService(name);
            }
            if (inflater == null) {
                //不能从页面的 LayoutInflater 复制：它按页面主题创建控件，弹窗按钮就不是 Material 样式
                inflater = LayoutInflater.from(getApplicationContext()).cloneInContext(this);
                inflater.setFactory2(new MaterialViewFactory());
            }
            return inflater;
        }
    }
}
