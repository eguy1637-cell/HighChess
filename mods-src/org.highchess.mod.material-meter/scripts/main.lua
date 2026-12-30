
-- «Материал и дебют»: материальный баланс и дебютная подсказка из встроенной книги.
local t = hc.localization.t
local values = { p = 1, n = 3, b = 3, r = 5, q = 9, k = 0 }
local order = { "q", "r", "b", "n", "p" }

local function counts(fen)
    local board = tostring(fen or ""):match("^([^%s]+)") or ""
    local white = { p = 0, n = 0, b = 0, r = 0, q = 0, k = 0 }
    local black = { p = 0, n = 0, b = 0, r = 0, q = 0, k = 0 }
    for i = 1, #board do
        local ch = board:sub(i, i)
        local lower = ch:lower()
        if values[lower] then
            if ch == lower then black[lower] = black[lower] + 1 else white[lower] = white[lower] + 1 end
        end
    end
    local wsum, bsum = 0, 0
    for k, v in pairs(values) do
        wsum = wsum + white[k] * v
        bsum = bsum + black[k] * v
    end
    return white, black, wsum, bsum
end

local function diffText(diff)
    if diff == 0 then return t("equal") end
    if diff > 0 then return string.format(t("white_lead"), string.format("%+.1f", diff)) end
    return string.format(t("black_lead"), string.format("%+.1f", -diff))
end

local function openingLine(g)
    local moves = g.moves or {}
    local initial = g.initialFen or hc.chess.startFen
    local count = #moves
    local parts = {}
    local last = moves[count]
    if last then
        local before = {}
        for i = 1, count - 1 do before[i] = moves[i] end
        if hc.chess.isBook(initial, table.concat(before, " "), last) then
            parts[#parts + 1] = t("last_is_book", { move = last })
        else
            parts[#parts + 1] = t("last_not_book", { move = last })
        end
    end
    local rec = hc.chess.bookMoves(initial, table.concat(moves, " "))
    if rec and #rec > 0 then
        parts[#parts + 1] = t("book_cont", { moves = table.concat(rec, ", ") })
    end
    if #parts == 0 then return nil end
    return table.concat(parts, " · ")
end

local function sideLine(label, csys)
    local parts = {}
    for _, k in ipairs(order) do
        local n = csys[k] or 0
        if n > 0 then
            local name = t("piece_" .. k)
            parts[#parts + 1] = string.format("%s %d", name, n)
        end
    end
    if #parts == 0 then return label .. ": —" end
    return label .. ": " .. table.concat(parts, ", ")
end

hc.ui.addWidget(t("widget_title"), function()
    local g = hc.game.current()
    if not g or not g.fen then return t("no_game") end
    local _, _, wsum, bsum = counts(g.fen)
    local diff = wsum - bsum
    local lines = {
        t("widget_line", { white = string.format("%.0f", wsum), black = string.format("%.0f", bsum), diff = diffText(diff) }),
    }
    if hc.settings.get("showOpening", true) then
        local hint = openingLine(g)
        if hint then lines[#lines + 1] = hint end
    end
    return table.concat(lines, "\n")
end)

hc.ui.addTab("material", t("tab_title"), function()
    local g = hc.game.current()
    if not g or not g.fen then return t("no_game") end
    local white, black, wsum, bsum = counts(g.fen)
    local lines = {
        t("tab_heading"),
        "",
        sideLine(t("white"), white) .. "  (" .. string.format("%.0f", wsum) .. ")",
        sideLine(t("black"), black) .. "  (" .. string.format("%.0f", bsum) .. ")",
        "",
        t("balance") .. ": " .. diffText(wsum - bsum),
        "",
    }
    if g.status then lines[#lines + 1] = t("status") .. ": " .. tostring(g.status) end
    if g.turn then lines[#lines + 1] = t("turn") .. ": " .. (g.turn == "white" and t("white") or t("black")) end
    local hint = openingLine(g)
    lines[#lines + 1] = ""
    lines[#lines + 1] = t("opening_heading")
    lines[#lines + 1] = hint or t("no_opening")
    return table.concat(lines, "\n")
end)
