# Ajay Jewellers – Android app

The phone side of the Ajay ERP (`ajay-erp`): catalogue, WhatsApp sharing, QR scanning, adding items with photos, and billing.
Stock, rates, customers and invoice numbers are the ERP's own. The app reaches them through the ERP's API (`/api/v1`), never the database directly.

## Before the first run
1. Use the ERP's `Claude-code` branch with the phone app changes added (`docs/SYNC_PROTOCOL.md` there has a section "The Android phone app"), and put it online with **https** before giving out the app: an ERP without these changes refuses returns of single items, payments by bank or cheque, GSTIN, the UPI ID and photo changes, and bills made offline with a cheque. Version 3.7 also needs the ERP's v8 changes for new items, items without a sub-category, photos on a bill and items that are not in the system. Version 3.8 needs the ERP's v9 changes for the vendor of an item. Such bills show as "Refused by the ERP" and can be sent again after the update. **Update the ERP first, then the phones.**
2. The shop's ERP, `https://erp.ajayjewellers.in`, is built in (`app/src/main/res/values/strings.xml` → `erp_default_url`). Staff type only mobile number and password. *Change* at the bottom of the sign-in page shows the address, for a test copy for example.
3. Build in Android Studio Narwhal (2025.1.1) or newer; accept its offer to download Android SDK 36. Gradle 8.13 and the build plugin 8.11.1 come by themselves. No `google-services.json` is needed any more.
4. Sign in with the mobile number and password of an ERP user. Give each person their own ERP user.

To try it against an ERP on a computer in the shop, use a **debug** build and an address like `http://192.168.1.10:3000` (sign-in page → *Change*). Release builds accept https only.

Version 3.10 and later need the ERP with product groups and the standard making charge (page *Making charge* in its menu). Update the ERP first, then all phones: an older app would show items with the standard making charge without any. Version 3.11 (dairy savings) needs nothing more from the ERP than 3.10. **Advanced** (3.13) needs an ERP with `/in-app.json`; with an older one the rest of the app works as before and these screens say that the ERP has to be updated.

## What each role can do (decided by the ERP)
| | Staff | Owner | Admin |
|---|---|---|---|
| Browse, share, scan, bill, collect due | ✓ | ✓ | ✓ |
| Take dairy instalments, use dairy savings on a bill | ✓ | ✓ | ✓ |
| Start a dairy scheme | | ✓ | ✓ |
| Sell on credit, returns, add or edit items and categories | | ✓ | ✓ |
| Give a discount above the staff limit | | ✓ | ✓ |
| Set the branch's UPI ID | | ✓ | ✓ |
| Confirm "same rate today" | | own rate | head office's rate |
| Change the branch's own selling rates | | ✓ | |
| Change head office's selling rates and the rates for buying old gold and silver | | | ✓ |

## Billing
- With internet, a bill is finished in the ERP at once: stock is checked and the bill number comes back.
- Without internet, it is saved on the phone with a provisional number (`OFF-…`) and sent when the app is open and the internet works. The same bill can never be recorded twice.
- If a bill made offline was priced with an old rate, the ERP keeps it under **Sync review**. When the owner has finished it there, the phone hears it with the next sync.
- **Staff discount limit**: set in the ERP (Money → Staff discount limit) by the admin or the branch owner. The phone gets it with each sync and refuses more, also without internet.
- **PAN** and **GSTIN** are optional. A PAN can be typed on the bill or under Customers, a GSTIN under Customers only. A PAN typed on a bill never replaces one the ERP already has. The GSTIN is printed on GST bills only, and its check letter is verified before it is saved.
- **Bank / cheque** is a way of paying for bills, dues and refunds, with an optional number. It works without internet too.
- **UPI QR**: made from the branch's UPI ID in the ERP with the exact amount. The owner or admin sets the ID (menu, Set UPI ID, or in the ERP). Staff cannot change it. A picture saved by an older version is shown only while the branch has no UPI ID. The app cannot see whether the money arrived.
- **Today's rate is not set**: a yellow line shows when a selling rate was last set before today. It only reminds; bills can still be made.
- A due payment that got no clear answer from the ERP stays on the phone. Tapping **Collect due** again sends the same one, and it is never recorded twice.
- A bill is priced with the branch's own rate where it has one, else head office's.
- GST bills and bills without GST both work without internet. An unregistered branch can only bill without GST.
- Items marked "This item has a HUID" ask for the HUID of every piece. The numbers come from the ERP's list for that branch, so it must have been loaded with internet. Numbers that came with a branch transfer are in the list of the new branch.
- **Item not in the system** (Sell screen; everybody who may bill, with and without internet): name, metal, karat or purity, weight, making, stone value, pieces and HUID are typed once. The ERP records the piece by itself when the bill is finished. Until then it can be changed by tapping its line.
- **Photos on the invoice**: the ERP prints the main photo of each item on A4 and A5 invoices. Tap the photo in the list on the Sell screen to take another one for that bill only; this needs internet. *Print the photos on the invoice* on the bill switches them off, and the phone remembers the choice.
- **Return items** (Bills, tap a bill; owner and admin, needs internet): choose the pieces that came back, and their HUID when only some came back. The ERP works out the value from the bill. What is still unpaid of that bill comes off the due first; the rest is paid back or kept as advance. Old gold stays with the shop, its value is part of the amount. If the answer of the ERP is lost, open the bill and tap Return items again: it is never recorded twice.
- Advance, gold entitlement, metal account and loyalty points on a bill, a rate typed for one bill, suppliers, purchases and loans: menu → **Advanced**.

## Dairy savings
Menu → **Dairy savings**, or a customer's account under Customers. The rules are the ERP's own (`erp/Dairy.java` follows its `dairy.engine.ts`).
- **List**: the schemes of the phone's branch, with search by name, mobile and scheme number. They are on the phone, so the list works without internet. *Due* is the number the ERP shows as *Missed*: instalments that should have been paid by now, with the month of the start.
- **Collect**: one or more instalments at once, by cash, UPI (with the QR), card or bank. The receipt can be shared as the ERP's PDF or printed on the small printer. Payments and the balance history are on the scheme's page.
- **Without internet** an instalment is kept on the phone with a provisional number (`OFF-…`), like a bill, and sent later for the time it was taken. It is listed under Bills until then and never recorded twice. If the ERP refuses it, for example because the rest was paid at the till meanwhile, it stays under Bills with the reason.
- An instalment is taken at the scheme's own branch only. The savings can be used on a bill at every branch.
- **On a bill**: once the customer is known, his schemes with money are shown. Enter an amount or tap *Use all*, at most 3 schemes on a bill. Using a bonus scheme before it is complete cancels its bonus, so a box has to be ticked. Works without internet too; the amount is then reserved on this phone.
- **New scheme** (+, owner and admin, needs internet): search the customer by name or mobile, or tap *Add new customer* (name, mobile, address, remarks; saved in the ERP at once). Then monthly amount, 6, 11 or 12 months, bonus and first day. If the answer of the ERP is lost, tap + again: it is never made twice.
- Converting savings to gold and correcting a balance: menu → Advanced → Dairy with all options.

## Custom orders
Menu → **Custom orders**: jewellery that is made for one customer. It is the ERP's own page inside the app, for everybody who sells, and needs internet and an ERP with custom orders (it says so when the ERP is older).

1. **New order**: the customer (search, or add with name, mobile and address), what is to be made, gold or silver, karat, estimated weight and cost, delivery date, remark, up to 8 photos of sample designs (camera or gallery) and the advance. The advance gets a receipt number and is in the day book at once.
2. **Give to a karigar** (owner, admin): he gets a job in the ERP. *Give metal* writes down the gold or silver he takes. *Send the work to the karigar* shares a slip with the designs, without price and customer.
3. **Ready: the piece is back** (owner, admin): the real weight and his labour. The metal leaves his account.
4. **Make the bill**: the normal bill with the real weight, today's rate and the branch's standard making charge; the advance is taken off by itself. When it is finished, the order is closed and shows the bill's number.

*Order slip for the customer* prints or shares a PDF. Orders that are due show under Reminders.

## Advanced: all other features of the ERP
Menu → **Advanced** opens four groups, one at a time: *Sell and customers*, *Stock*, *Money and reports*, *Admin and settings*. Each row opens the ERP's own page inside the app (`ErpPageActivity`), so the rules are always the ERP's. Staff, owner and admin see the rows their role allows (`erp/ErpScreens.java`, which follows `lib/nav.ts` in the ERP).
- These pages need internet. The app's own screens (Sell, Items, Bills, Customers, Dairy savings) stay as they are and also work without it.
- The page uses the app's sign-in and the phone's branch. It never gets the refresh code, and a page of another website gets nothing.
- PDFs open in the phone's PDF app, *Send* and *Download* open the share list, tags use Android's print screen, photos come from the camera or the gallery.
- Back closes an open window first, then goes one page back, then returns to the app.
- If a payment or bill made there was not confirmed by the ERP, the line at the top of the start page says so. A tap opens and sends it. Nobody can log out before that.
- The page shows with Android's own web view. On a very old phone it has to be updated in the Play Store ("Android System WebView").

## Categories
Metal → group (Ladies, Gents, Bachha, Others) → category → sub-category (design), as in the ERP. Where a category is offered, its pictures and its code are set in the ERP under **Categories** (also menu → Advanced → Stock); nothing of it is built into the app. It arrives with the next sync (pull down to sync at once).
- The start page shows what is offered for the chosen metal and group, also while it has no items, and any other category that has such items.
- The picture is the one chosen in the ERP for that place, for example another ring for gents than for ladies. Without one it is the photo of the newest item.
- The second row (All, Ladies, Gents, Bachha, Others) offers what there is. Items that belong to no group yet are always shown inside their category.

## Items
**New item**: photo and gross weight are all that has to be entered each time. Metal, group, category, design, karat or purity, vendor and the custom making charge are filled in from the last item (of the same category, when the form is opened there). *Recent* has the latest kinds of items as buttons. **Save and add next** keeps the form open for the next item of the same kind and shows the code of the one that was saved. Never filled in: photo, weights, HUID, stone value, pieces, description. Size, stone weight, handmade or machine-made go into the description, under *More details*.
**Product code**: given by the ERP, for example `SIL-LAD-PAY-0001`. Old codes such as `G-000001` stay valid.
**Making charge**: without the tick *Custom making charge* the branch's standard one counts (ERP: Money → Making charge). With the tick the item has its own.

Pieces: 1 if left empty (or one for each HUID typed). The sub-category is optional; an item without one is listed beside the sub-categories. Tick *This item has a HUID* to type its HUID numbers. When an item is changed, **Add pieces** adds stock at the phone's branch, with their HUIDs. A HUID for a piece that is in stock already: leave *Add pieces* empty and type only the number. If the answer of the ERP is lost, press Save again: nothing is added twice.

**Vendor** (optional): who made or supplied the item, for quality questions later. It is chosen from the ERP's suppliers, or added in the form with a name and mobile number. Owners and the admin see it on the item's page; sales staff do not. The list of vendors needs internet.

## Photos
In the item form, tap a small photo to make it the main photo, move it or remove it. Changes are saved together with the item.

## Printer
Tags and receipts go to the paired "Seznik 2 in 1 printer". Another paired printer can be chosen in the menu (Choose printer), with a test print. Tags are sent in the CPCL language, so a printer for tags must understand CPCL.

## Android 16
The app targets Android 16 (API 36). `ShopApp` keeps screens clear of the status bar and the navigation buttons on Android 15 and newer, and `enableOnBackInvokedCallback="false"` in the manifest keeps the Back button working as before. Look at every screen once on an Android 15 or 16 phone before giving out a new version.

## Old data
Versions up to 2.7 stored everything in `brand_outlet.db` on the phone and in Firebase. Version 3 does not read or delete either of them. Old number-only QR tags are not recognised; print new tags.

## Code
`erp/` ERP connection, pricing, billing, returns, sync · `billing/` cart and bill screens · `database/` this phone's copy of the ERP and bills waiting to be sent · `fragment/`, `adapter/` screens · `activity/ErpPageActivity` pages of the ERP.
`./gradlew testDebugUnitTest` checks that prices match the ERP's.
