package com.campusfood.client.view;

import com.campusfood.client.CampusFoodApp;
import javafx.scene.Parent;

/**
 * Abstract base class of every screen (Template Method pattern): the application
 * asks a view for its root node, and the view builds its content lazily the first
 * time via {@link #createContent()}, which each subclass must implement.
 */
public abstract class BaseView {

    protected final CampusFoodApp app;
    private Parent root;

    protected BaseView(CampusFoodApp app) {
        this.app = app;
    }

    /** Builds the scene graph of this screen. Called once. */
    protected abstract Parent createContent();

    /** @return the text shown in the window title while this view is visible */
    public abstract String getTitle();

    public final Parent getRoot() {
        if (root == null) {
            root = createContent();
        }
        return root;
    }

    /** Called after the view became visible. */
    public void onShow() {
    }

    /** Called before the view is replaced by another view. */
    public void onHide() {
    }
}
