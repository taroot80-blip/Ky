package com.almaateeq.kiboardi;

import android.app.Activity;
import android.widget.Toast;
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import java.util.Collections;
import java.util.List;

/**
 * الشراء من داخل التطبيق (Google Play Billing 8): منتج لمرة واحدة kiboardi_full
 * يفتح اللوحة دائمًا بعد التجربة ويرفع الإعلانات. يُنشأ المنتج بالمعرّف نفسه في Play Console.
 */
final class Billing {
    static final String PRODUCT = "kiboardi_full";
    private static BillingClient client;
    private static ProductDetails details;
    private static Activity act;
    private static Runnable changed;

    static void start(Activity a, Runnable onChange) {
        act = a;
        changed = onChange;
        if (client == null) {
            client = BillingClient.newBuilder(a.getApplicationContext())
                    .setListener(Billing::onPurchases)
                    .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                    .enableAutoServiceReconnection()
                    .build();
        }
        if (client.isReady()) { load(); refresh(a, false); return; }
        client.startConnection(new BillingClientStateListener() {
            @Override public void onBillingSetupFinished(BillingResult r) {
                if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) { load(); refresh(act, false); }
            }
            @Override public void onBillingServiceDisconnected() {}
        });
    }

    private static void load() {
        QueryProductDetailsParams p = QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT).setProductType(BillingClient.ProductType.INAPP).build()))
                .build();
        client.queryProductDetailsAsync(p, (r, result) -> {
            List<ProductDetails> l = result.getProductDetailsList();
            if (r.getResponseCode() == BillingClient.BillingResponseCode.OK && l != null && !l.isEmpty()) {
                details = l.get(0);
                notifyChange();
            }
        });
    }

    /** يتحقق من المشتريات السابقة على هذا الحساب (عند الفتح، وزر «استعادة الشراء»). */
    static void refresh(Activity a, boolean tell) {
        if (client == null || !client.isReady()) {
            if (tell) Toast.makeText(a, I18n.t("تعذّر الاتصال بـ Google Play، حاول بعد قليل", "Couldn’t reach Google Play; try again shortly"), Toast.LENGTH_SHORT).show();
            return;
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                (r, list) -> {
                    if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
                    boolean found = false;
                    for (Purchase p : list) if (handle(p)) found = true;
                    final boolean has = found;
                    Unlock.setOwned(a, has);
                    notifyChange();
                    if (tell) a.runOnUiThread(() -> Toast.makeText(a,
                            has ? I18n.t("✓ استُعيد شراؤك", "✓ Your purchase was restored") : I18n.t("لا يوجد شراء سابق على حساب Google هذا", "No previous purchase on this Google account"), Toast.LENGTH_LONG).show());
                });
    }

    static void buy(Activity a) {
        if (details == null) {
            Toast.makeText(a, I18n.t("جارٍ الاتصال بـ Google Play، حاول بعد لحظات", "Connecting to Google Play; try again in a moment"), Toast.LENGTH_SHORT).show();
            start(a, changed);
            return;
        }
        BillingFlowParams f = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(
                        BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()))
                .build();
        client.launchBillingFlow(a, f);
    }

    static String price() {
        ProductDetails.OneTimePurchaseOfferDetails o = details == null ? null : details.getOneTimePurchaseOfferDetails();
        return o == null ? "" : o.getFormattedPrice();
    }

    private static void onPurchases(BillingResult r, List<Purchase> list) {
        if (r.getResponseCode() == BillingClient.BillingResponseCode.OK && list != null) {
            boolean has = false;
            for (Purchase p : list) if (handle(p)) has = true;
            if (has && act != null) {
                Unlock.setOwned(act, true);
                act.runOnUiThread(() -> Toast.makeText(act, I18n.t("✓ شكرًا لك! كيبوردي الكاملة مفعّلة بلا إعلانات", "✓ Thank you! The full version of Kiboardi is active, with no ads"), Toast.LENGTH_LONG).show());
            }
            notifyChange();
        } else if (r.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED && act != null) {
            refresh(act, true);
        }
    }

    /** يقبل الشراء المكتمل ويؤكده لـ Google (وإلا استُرد المبلغ بعد 3 أيام). */
    private static boolean handle(Purchase p) {
        if (!p.getProducts().contains(PRODUCT) || p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) return false;
        if (!p.isAcknowledged()) {
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(), r -> {});
        }
        return true;
    }

    private static void notifyChange() {
        Activity a = act;
        Runnable c = changed;
        if (a != null && c != null) a.runOnUiThread(c);
    }

    private Billing() {}
}
