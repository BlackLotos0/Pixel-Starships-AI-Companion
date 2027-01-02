package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.blacklotos0.pixelstarships.core.ShipHullGrid;

import org.json.JSONArray;
import org.json.JSONObject;

final class ShipLayoutView extends View {
    interface CellListener {
        void onCellTapped(int column, int row);
    }

    interface RoomMoveListener {
        void onRoomMoved(int roomIndex, int column, int row, boolean returnToInventory);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private JSONArray rooms = new JSONArray();
    private int columns = 10;
    private int rows = 8;
    private ShipHullGrid hullGrid = new ShipHullGrid(10, 8, "");
    private CellListener listener;
    private RoomMoveListener moveListener;
    private int draggedRoom = -1;
    private int grabOffsetX;
    private int grabOffsetY;
    private int previewX;
    private int previewY;
    private float downX;
    private float downY;
    private boolean moved;
    private boolean dropOutside;
    private boolean panning;
    private boolean panned;
    private boolean pinching;
    private float panStartOffsetX;
    private float panStartOffsetY;
    private float scaleFactor = 1f;
    private float offsetX;
    private float offsetY;
    private final ScaleGestureDetector scaleDetector;

    ShipLayoutView(Context context) {
        super(context);
        setMinimumHeight((int) (300 * getResources().getDisplayMetrics().density));
        setBackgroundColor(0xff101923);
        setContentDescription("Сетка корабля");
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float oldCell = cellSize();
                float focusX = detector.getFocusX();
                float focusY = detector.getFocusY();
                float oldLeft = (getWidth() - columns * oldCell) / 2f + offsetX;
                float oldTop = (getHeight() - rows * oldCell) / 2f + offsetY;
                float contentX = (focusX - oldLeft) / oldCell;
                float contentY = (focusY - oldTop) / oldCell;
                scaleFactor = Math.max(0.55f, Math.min(3f, scaleFactor * detector.getScaleFactor()));
                float newCell = cellSize();
                offsetX = focusX - contentX * newCell - (getWidth() - columns * newCell) / 2f;
                offsetY = focusY - contentY * newCell - (getHeight() - rows * newCell) / 2f;
                invalidate();
                return true;
            }
        });
    }

    void setLayout(int columns, int rows, String hullMask, JSONArray rooms) {
        this.columns = columns;
        this.rows = rows;
        this.hullGrid = new ShipHullGrid(columns, rows, hullMask);
        this.rooms = rooms;
        invalidate();
    }

    void setCellListener(CellListener listener) {
        this.listener = listener;
    }

    void setRoomMoveListener(RoomMoveListener listener) {
        moveListener = listener;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cell = cellSize();
        float left = (getWidth() - columns * cell) / 2f + offsetX;
        float top = (getHeight() - rows * cell) / 2f + offsetY;

        paint.setColor(0xff263746);
        paint.setStyle(Paint.Style.FILL);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                boolean insideHull = hullGrid.isPlayable(x, y);
                if (insideHull) {
                    paint.setColor(hullGrid.isExpansionCell(x, y) ? 0xff354958 : 0xff263746);
                    canvas.drawRect(
                            left + x * cell + 1,
                            top + y * cell + 1,
                            left + (x + 1) * cell - 1,
                            top + (y + 1) * cell - 1,
                            paint
                    );
                }
            }
        }
        for (int i = 0; i < rooms.length(); i++) {
            if (i == draggedRoom) {
                continue;
            }
            JSONObject room = rooms.optJSONObject(i);
            if (room == null) {
                continue;
            }
            drawRoom(canvas, room, left, top, cell, room.optInt("x"), room.optInt("y"), 255);
        }
        if (draggedRoom >= 0) {
            JSONObject room = rooms.optJSONObject(draggedRoom);
            if (room != null) {
                drawRoom(canvas, room, left, top, cell, previewX, previewY, moved ? 190 : 255);
            }
        }

        paint.setStyle(Paint.Style.STROKE);
        hullGrid.forEachEdge((x1, y1, x2, y2, boundary) -> {
            paint.setColor(boundary ? 0xff9eb8ca : 0xff6e8799);
            paint.setStrokeWidth(boundary ? 2f : 1f);
            canvas.drawLine(left + x1 * cell, top + y1 * cell,
                    left + x2 * cell, top + y2 * cell, paint);
        });
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffd5e0e8);
        paint.setTextSize(12 * getResources().getDisplayMetrics().density);
        if(dropOutside&&draggedRoom>=0){paint.setColor(0xffffb74d);canvas.drawText("Отпустите — вернуть отсек в инвентарь",8,getHeight()-8,paint);}
        else canvas.drawText(hullGrid.hasKnownMask() ? "Перетащите отсек; за корпусом — убрать" : "Свободная сетка: форма корпуса неизвестна", 8, getHeight() - 8, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN || event.getPointerCount() > 1 || scaleDetector.isInProgress()) {
            pinching = true;
            draggedRoom = -1;
            dropOutside = false;
            panning = false;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) pinching = false;
            invalidate();
            return true;
        }
        if (pinching) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) pinching = false;
            return true;
        }
        float cell = cellSize();
        float left = (getWidth() - columns * cell) / 2f + offsetX;
        float top = (getHeight() - rows * cell) / 2f + offsetY;
        int column = (int) Math.floor((event.getX() - left) / cell);
        int row = (int) Math.floor((event.getY() - top) / cell);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                draggedRoom = roomAt(column, row);
                moved = false;
                dropOutside = false;
                panned = false;
                panning = draggedRoom < 0;
                panStartOffsetX = offsetX;
                panStartOffsetY = offsetY;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (draggedRoom >= 0) {
                    JSONObject room = rooms.optJSONObject(draggedRoom);
                    grabOffsetX = column - room.optInt("x");
                    grabOffsetY = row - room.optInt("y");
                    previewX = room.optInt("x");
                    previewY = room.optInt("y");
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                float dragThreshold = 6 * getResources().getDisplayMetrics().density;
                if (draggedRoom >= 0) {
                    JSONObject room = rooms.optJSONObject(draggedRoom);
                    if (room != null && (Math.abs(event.getX() - downX) > dragThreshold
                            || Math.abs(event.getY() - downY) > dragThreshold)) {
                        previewX = column - grabOffsetX;
                        previewY = row - grabOffsetY;
                        moved = moved || previewX != room.optInt("x") || previewY != room.optInt("y");
                        dropOutside=ShipDropPolicy.returnToInventory(true,false,false,event.getX(),event.getY(),getWidth(),getHeight(),column,row,hullGrid);
                        invalidate();
                    }
                } else if (panning && (Math.abs(event.getX() - downX) > dragThreshold
                        || Math.abs(event.getY() - downY) > dragThreshold)) {
                    offsetX = panStartOffsetX + event.getX() - downX;
                    offsetY = panStartOffsetY + event.getY() - downY;
                    panned = true;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (draggedRoom >= 0) {
                    int movedRoom = draggedRoom;
                    JSONObject room=rooms.optJSONObject(movedRoom);
                    float threshold=6*getResources().getDisplayMetrics().density;
                    boolean realDrag=moved||dropOutside||Math.abs(event.getX()-downX)>threshold||Math.abs(event.getY()-downY)>threshold;
                    boolean outside=ShipDropPolicy.returnToInventory(realDrag,false,false,event.getX(),event.getY(),getWidth(),getHeight(),column,row,hullGrid);
                    // Recompute from actual release, not the last MOVE event.
                    final int targetX=column-grabOffsetX,targetY=row-grabOffsetY;
                    draggedRoom = -1;dropOutside=false;
                    if(realDrag&&moveListener!=null&&room!=null){
                        if(outside||targetX!=room.optInt("x")||targetY!=room.optInt("y"))
                            moveListener.onRoomMoved(movedRoom,targetX,targetY,outside);
                    }else if(!realDrag&&listener != null && column >= 0 && column < columns && row >= 0 && row < rows) {
                        listener.onCellTapped(column, row);
                    }
                } else if (!panned && listener != null && column >= 0 && column < columns && row >= 0 && row < rows) {
                    if (hullGrid.isPlayable(column, row)) {
                        listener.onCellTapped(column, row);
                    }
                }
                panning = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                draggedRoom = -1;
                dropOutside = false;
                panning = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private int roomAt(int column, int row) {
        for (int i = rooms.length() - 1; i >= 0; i--) {
            JSONObject room = rooms.optJSONObject(i);
            if (room != null && ((room.optInt("width", 0) <= 0 || room.optInt("height", 0) <= 0)
                    ? column == room.optInt("x") && row == room.optInt("y")
                    : column >= room.optInt("x") && column < room.optInt("x") + room.optInt("width")
                    && row >= room.optInt("y") && row < room.optInt("y") + room.optInt("height"))) {
                return i;
            }
        }
        return -1;
    }

    private void drawRoom(
            Canvas canvas,
            JSONObject room,
            float left,
            float top,
            float cell,
            int x,
            int y,
            int alpha
    ) {
        int width = room.optInt("width", 0);
        int height = room.optInt("height", 0);
        if (width <= 0 || height <= 0) {
            paint.setColor(0xffffb300);
            paint.setAlpha(alpha);
            float markerX = left + x * cell + cell * 0.18f;
            float markerY = top + y * cell + cell * 0.18f;
            canvas.drawCircle(markerX, markerY, Math.max(4, cell * 0.12f), paint);
            paint.setColor(0xff202020);
            paint.setAlpha(alpha);
            paint.setTextSize(Math.max(9, cell * 0.16f));
            canvas.drawText("?", markerX + cell * 0.12f, markerY + cell * 0.06f, paint);
            paint.setAlpha(255);
            return;
        }
        paint.setColor(roomCategoryColor(room));
        paint.setAlpha(alpha);
        RectF rectangle = new RectF(
                left + x * cell + 2,
                top + y * cell + 2,
                left + (x + width) * cell - 2,
                top + (y + height) * cell - 2
        );
        canvas.drawRoundRect(rectangle, 5, 5, paint);
        paint.setColor(0xffffffff);
        paint.setAlpha(alpha);
        paint.setTextSize(Math.max(9, cell * 0.18f));
        canvas.drawText(room.optString("name", "Отсек"), rectangle.left + 5, rectangle.centerY(), paint);
        paint.setAlpha(255);
    }

    /** Stable category colors for the ship plan; room geometry is intentionally unchanged. */
    private int roomCategoryColor(JSONObject room) {
        String name = room.optString("name", "").toLowerCase(java.util.Locale.ROOT);
        String type = room.optString("type", "").toLowerCase(java.util.Locale.ROOT);
        String category = room.optString("category", "").toLowerCase(java.util.Locale.ROOT);
        String section = room.optString("section", "").toLowerCase(java.util.Locale.ROOT);
        String key = name + " " + type + " " + category + " " + section;

        // Armor plating: neutral steel gray, distinct from powered defense systems.
        if (containsAny(key, "armor", "armour", "броня", "бронеплит", "бронев")) {
            return 0xff78838d;
        }
        // Lifts: distinct orange for vertical ship infrastructure.
        if (containsAny(key, "lift", "elevator", "лифт", "подъёмник", "подъемник")) {
            return 0xffc47735;
        }

        // Weapons and missile systems: red/orange.
        if (containsAny(key, "missile", "rocket", "launcher", "torpedo", "cannon", "laser",
                "blaster", "phaser", "railgun", "beam", "weapon", "оруд", "пушк", "ракет", "торпед")) {
            return 0xffb94b4b;
        }
        // Hangars, drones and craft: amber.
        if (containsAny(key, "hangar", "drone", "craft", "fighter", "droid", "ангар", "дрон", "истреб", "дроид")) {
            return 0xffbd8738;
        }
        // Shields and defensive systems: blue.
        if (containsAny(key, "shield", "defen", "point defense", "pvo", "щз", "щит", "защит", "брон")) {
            return 0xff397eae;
        }
        // Power generation and storage: yellow.
        if (containsAny(key, "reactor", "battery", "power", "generator", "энерг", "реактор", "батар")) {
            return 0xffa58a32;
        }
        // Mobility and sensors: teal.
        if (containsAny(key, "engine", "thruster", "warp", "radar", "sensor", "cloak", "двиг", "радар", "маскиров", "сенсор")) {
            return 0xff368f83;
        }
        // Medical and crew support: green.
        if (containsAny(key, "medical", "medbay", "healing", "training", "quarters", "мед", "леч", "казарм", "экипаж")) {
            return 0xff548b58;
        }
        // Production, storage and infrastructure: purple.
        if (containsAny(key, "factory", "storage", "laboratory", "lab", "mining", "производ", "склад", "лаборат", "добыч")) {
            return 0xff8063a6;
        }
        return 0xff596b7b;
    }

    private boolean containsAny(String value, String... tokens) {
        for (String token : tokens) {
            if (value.contains(token)) return true;
        }
        return false;
    }

    private float cellSize() {
        float horizontal = getWidth() / (float) Math.max(1, columns);
        float vertical = getHeight() / (float) Math.max(1, rows);
        return Math.max(1, Math.min(horizontal, vertical)) * scaleFactor;
    }
}
