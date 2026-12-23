import io

p = 'res/values/styles.xml'
s = io.open(p, encoding='utf-8').read()
anchor = '    <style name="AppTheme" parent="@android:style/Theme.DeviceDefault.Light.NoActionBar">'
add = """    <!-- OURS: the invite code's own line - monospaced and bold, the way the code the owner reads out
         is drawn. It is a style, not a Typeface call, so the screens do not spell a typeface out. -->
    <style name="NativeInviteCode" parent="">
        <item name="android:fontFamily">monospace</item>
        <item name="android:textStyle">bold</item>
    </style>

"""
assert s.count(anchor) == 1
s = s.replace(anchor, add + anchor)
io.open(p, 'w', encoding='utf-8').write(s)

p = 'java/com/devicehealth/app/NativeDashSections.java'
s = io.open(p, encoding='utf-8').read()
old = """        value.setTextSize(30);
        value.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        value.setTextColor(c.accent);
        value.setGravity(Gravity.CENTER);
        value.setLetterSpacing(0.18f);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setPadding(0, dp(10), 0, dp(10));
        TextView n = new TextView(host);
        n.setText(noteText);"""
new = """        value.setTextSize(30);
        value.setTextAppearance(R.style.NativeInviteCode);
        value.setTextColor(c.accent);
        value.setGravity(Gravity.CENTER);
        value.setLetterSpacing(0.18f);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setPadding(0, dp(10), 0, dp(10));
        TextView n = new TextView(host);
        n.setText(noteText);"""
assert s.count(old) == 1
s = s.replace(old, new)
io.open(p, 'w', encoding='utf-8').write(s)
print('typeface moved into a style')
