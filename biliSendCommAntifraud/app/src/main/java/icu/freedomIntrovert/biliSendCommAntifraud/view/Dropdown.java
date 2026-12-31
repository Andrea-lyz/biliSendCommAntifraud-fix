package icu.freedomIntrovert.biliSendCommAntifraud.view;

import android.view.View;

import androidx.annotation.IdRes;

import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.util.List;

/** 弹窗里的下拉选择框，默认选中第一项 */
public class Dropdown {
    private int position = 0;

    public Dropdown(View dialogView, @IdRes int id, List<String> items) {
        MaterialAutoCompleteTextView view = dialogView.findViewById(id);
        view.setSimpleItems(items.toArray(new String[0]));
        if (!items.isEmpty()) {
            view.setText(items.get(0), false);
        }
        view.setOnItemClickListener((parent, itemView, position, itemId) -> this.position = position);
    }

    public int getPosition() {
        return position;
    }
}
