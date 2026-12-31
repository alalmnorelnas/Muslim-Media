package com.MuslimMedia.ans;

import android.animation.*;
import android.app.*;
import android.content.*;
import android.content.Intent;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.net.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.text.style.*;
import android.util.*;
import android.view.*;
import android.view.View.*;
import android.view.animation.*;
import android.webkit.*;
import android.widget.*;
import android.widget.LinearLayout;
import androidx.annotation.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import com.MuslimMedia.ans.youtube.SawnYoutubeExtractor;
import com.MuslimMedia.ans.youtube.SawnYoutubeActivity;
import java.io.*;
import java.text.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

@androidx.media3.common.util.UnstableApi
public class IntentFilterRecieveActivity extends AppCompatActivity {

	private LinearLayout linear1;

	private Intent i = new Intent();

	@Override
	protected void onCreate(Bundle _savedInstanceState) {
		super.onCreate(_savedInstanceState);
		setContentView(R.layout.intent_filter_recieve);
		initialize(_savedInstanceState);
		initializeLogic();
		AmiriFont.applyToActivity(this);
	}

	private void initialize(Bundle _savedInstanceState) {
		linear1 = findViewById(R.id.linear1);
	}

	private void initializeLogic() {
		_intent_filter();
	}

	private boolean isSafeExternalUrl(String value) {
		return LinkRouter.isSafeHttpUrl(value);
	}

	public void _intent_filter() {
		try {
			String data = getIntent().getDataString();
			if (data == null && Intent.ACTION_SEND.equals(getIntent().getAction())) {
				CharSequence sharedText = getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);
				data = sharedText == null ? null : extractUrl(sharedText.toString());
			}
			if (!isSafeExternalUrl(data)) {
				finish();
				return;
			}
			i.setClass(getApplicationContext(), SocialMediaActivity.class);
			i.putExtra("data", data);
			startActivity(i);
			finish();
		}
		catch(Exception e) {
			Log.e("IntentFilter", "Could not route shared URL", e);
			finish();
		}
	}

	private String extractUrl(String text) {
		if (text == null) return null;
		for (String part : text.trim().split("\\s+")) {
			if (LinkRouter.isSafeHttpUrl(part)) return part;
		}
		return null;
	}



	@Deprecated
	public void showMessage(String _s) {
		AmiriFont.makeText(getApplicationContext(), _s, Toast.LENGTH_SHORT).show();
	}

	@Deprecated
	public int getLocationX(View _v) {
		int _location[] = new int[2];
		_v.getLocationInWindow(_location);
		return _location[0];
	}

	@Deprecated
	public int getLocationY(View _v) {
		int _location[] = new int[2];
		_v.getLocationInWindow(_location);
		return _location[1];
	}

	@Deprecated
	public int getRandom(int _min, int _max) {
		Random random = new Random();
		return random.nextInt(_max - _min + 1) + _min;
	}

	@Deprecated
	public ArrayList<Double> getCheckedItemPositionsToArray(ListView _list) {
		ArrayList<Double> _result = new ArrayList<Double>();
		SparseBooleanArray _arr = _list.getCheckedItemPositions();
		for (int _iIdx = 0; _iIdx < _arr.size(); _iIdx++) {
			if (_arr.valueAt(_iIdx)) {
				_result.add((double)_arr.keyAt(_iIdx));
			}
		}
		return _result;
	}

	@Deprecated
	public float getDip(int _input) {
		return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, _input, getResources().getDisplayMetrics());
	}

	@Deprecated
	public int getDisplayWidthPixels() {
		return getResources().getDisplayMetrics().widthPixels;
	}

	@Deprecated
	public int getDisplayHeightPixels() {
		return getResources().getDisplayMetrics().heightPixels;
	}
}
