package io.github.wboat.touchcat.access;

// Shizuku reserves this transaction for terminating the temporary user service.
interface ITouchCatAccess {
    oneway void destroy() = 16777114;
    int applyToTouchCat(int operation) = 1;
}
