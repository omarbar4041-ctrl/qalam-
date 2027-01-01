tap('دفتر جديد', 'New notebook'); shot('2-new')
tap('إنشاء', 'Create', wait=5); shot('3-editor')
for i in range(3):
    adb('shell', 'input', 'swipe', str(600 + i * 250), '700', str(780 + i * 250), '900', '400')
time.sleep(1); shot('4-written')
adb('shell', 'input', 'keyevent', 'BACK'); time.sleep(2)
tap('حفظ التعديلات', 'Save changes'); shot('5-library')
