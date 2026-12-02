# MessMate — Phase 6 (Web Admin Panel)

## Firebase (একবার)
1. console.firebase.google.com → নতুন project (Spark; billing যুক্ত করবেন না)।
2. Android app যোগ করুন, package: `com.messmate.app`। SHA-1 দিন (signing ফাইলে আছে)।
3. Authentication → Email/Password ও Google চালু করুন।
4. Firestore Database তৈরি করুন (location: asia-south1; পরে বদলানো যায় না)।
5. Firestore → Rules-এ `firestore.rules` পেস্ট করে Publish করুন।
6. **SHA-1 ও Google চালুর পরে** `google-services.json` নামিয়ে `app/` ফোল্ডারে রাখুন।

## GitHub
1. Private repository বানিয়ে এই ফোল্ডারের ভেতরের সব ফাইল আপলোড করুন।
   `.github/workflows/build.yml` আপলোড হয়েছে কিনা দেখুন (hidden ফোল্ডার বাদ পড়তে পারে; তাহলে Add file → Create new file দিয়ে বানান)।
2. Settings → Secrets and variables → Actions: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD` যোগ করুন।
3. Actions → Build APK → শেষ হলে `MessMate-apk` নামান।

## প্রথম Controller
অ্যাপে অ্যাকাউন্ট খুলুন → Firestore-এ `users/{আপনার id}`-তে `status` = `active` করুন এবং `roles` array-তে `controller` যোগ করুন।
এরপর বাকি সদস্যদের অ্যাপ থেকেই অনুমোদন দেবেন।

## Phase 1 থেকে আপডেট
1. নতুন ফাইলগুলো একই repository-তে আপলোড করুন (`app/google-services.json` মুছবেন না)।
2. Firestore → Rules-এ নতুন `firestore.rules` Publish করুন।
3. প্রথমে Controller অ্যাপ খুলুন (ইন্টারনেটসহ); এতে মিল কনফিগারেশন তৈরি হবে।

ডিফল্ট সময়সীমা: নাস্তা আগের দিন 22:00, দুপুর একই দিন 08:00, রাত একই দিন 15:00।

## Phase 3 আপডেট
1. ফাইল আপলোড করুন, নতুন `firestore.rules` Publish করুন।
2. Controller অ্যাপ খুলে Market ট্যাবে যান (কনফিগারেশন তৈরি হবে)।

## রিসিট সার্ভিস (মেসের আলাদা Gmail দিয়ে)
1. script.google.com → New project → `apps-script/Code.gs` পেস্ট করুন।
2. `API_KEY` (Web API Key) ও `PROJECT_ID` বসান (Firebase → Project settings → General)।
3. `setup` ফাংশন একবার Run করে অনুমতি দিন।
4. Deploy → New deployment → Web app; Execute as: **Me**, Who has access: **Anyone**।
5. `/exec` দিয়ে শেষ হওয়া URL অ্যাপে Market → Settings-এ দিন।

URL না দেওয়া পর্যন্ত রিসিট বাধ্যতামূলক হবে না।

## Phase 4 আপডেট
1. ফাইল আপলোড করুন, নতুন `firestore.rules` Publish করুন।
2. Controller: Accounts ট্যাব → "এ মাসের হিসাব চালু করুন"। নতুন সদস্য এলে একই জায়গা থেকে যোগ করুন।

## হিসাবের নিয়ম
- মিল রেট = মিলের খাতের অনুমোদিত খরচ ÷ আজ পর্যন্ত মোট ওজনসহ মিল।
- Fixed চার্জ যে খাতের, সেই খাতের আসল বিল আবার ভাগ হয় না; পার্থক্য ফান্ডে দেখায়।
- চার্জ নেই এমন অন্য খরচ সমান ভাগ হয়।
- বাকি = আগের জের + খরচ − যাচাইকৃত জমা (ধনাত্মক = বকেয়া)।

## Phase 5 আপডেট
1. ফাইল আপলোড করুন, নতুন `firestore.rules` Publish করুন।
2. মাস বন্ধ: Accounts → মাস বাছুন → "মাস বন্ধ করুন" (শেষ দিন বা পরে; ফেরানো যায় না)।
3. বন্ধ মাসের ভুল ঠিক করতে চলতি মাসে "সমন্বয় এন্ট্রি" দিন।

## Phase 6: Web Panel
1. Firebase → Project settings → Your apps → Web app যোগ করুন, "Also set up Firebase Hosting" টিক দিন।
2. Build → Hosting → Get started (CLI ধাপগুলো শুধু Next দিন)।
3. Project settings → Service accounts → Generate new private key। নামানো JSON-এর পুরো লেখা GitHub Secret `FIREBASE_SERVICE_ACCOUNT`-এ দিন, তারপর ফাইলটি মুছে ফেলুন। **এটি repo-তে বা কাউকে দেবেন না।**
4. ফাইল আপলোড করুন (`.github/workflows/web.yml` সহ)। Actions → Deploy Web Panel → Run workflow।
5. ঠিকানা: `https://<project-id>.web.app` (Controller অ্যাকাউন্টে লগইন)।

Permission error হলে: Google Cloud Console → IAM → `firebase-adminsdk` অ্যাকাউন্টে **Firebase Hosting Admin** role দিন।
Rules আগের মতোই Console-এ Publish করতে হয় (Phase 6-এ rules বদলায়নি)।
