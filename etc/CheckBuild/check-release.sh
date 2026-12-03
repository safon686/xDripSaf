#!/bin/bash
f="./app/build/outputs/apk/prod/release/app-prod-release-unsigned.apk"
if [ ! -s "$f" ]
then
echo "APK doesn't exist"
exit 5
fi
s=`du -B 1048576 "$f" | cut -f1 | tr -dc '0-9'`
# The watch installer's Conscrypt native libraries add about 5 MB to the phone APK.
if [ $s -lt 20 ] || [ $s -gt 30 ]
then
echo "APK out of size range @ ${s}M"
exit 5
fi
f="./wear/build/outputs/apk/prod/release/wear-prod-release-unsigned.apk"
if [ ! -s "$f" ]
then
echo "Wear APK doesn't exist"
exit 5
fi
s=`du -B 1048576 "$f" | cut -f1 | tr -dc '0-9'`
if [ $s -lt 2 ] || [ $s -gt 4 ]
then
echo "Wear APK out of size range @ ${s}M"
exit 5
fi
