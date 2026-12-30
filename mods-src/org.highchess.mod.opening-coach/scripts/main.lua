
-- «Дебютный тренер»: рекомендации встроенной книги для текущей партии.
local t = hc.localization.t

local function context(g)
    local moves = g.moves or {}
    local initial = g.initialFen or hc.chess.startFen
    local last = moves[#moves]
    local before = {}
    for i = 1, #moves - 1 do before[i] = moves[i] end
    local isBook = last ~= nil and hc.chess.isBook(initial, table.concat(before, " "), last)
    local rec = hc.chess.bookMoves(initial, table.concat(moves, " "))
    return last, isBook, rec or {}, #moves
end

local function formatMove(uci, number)
    local from, to = uci:sub(1, 2), uci:sub(3, 4)
    local promo = uci:sub(5, 5)
    local s = from .. "→" .. to
    if promo ~= "" then s = s .. "=" .. promo:upper() end
    if hc.settings.get("showMoveNumbers", true) then
        return string.format("%d. %s", number, s)
    end
    return s
end

hc.ui.addWidget(t("widget_title"), function()
    local g = hc.game.current()
    if not g or not g.fen then return t("no_game") end
    local last, isBook, rec, count = context(g)
    local lines = {}
    if last then
        if isBook then lines[#lines + 1] = t("in_book", { move = last })
        else lines[#lines + 1] = t("out_book", { move = last }) end
    end
    if #rec > 0 then
        local top = {}
        for i = 1, math.min(#rec, 4) do top[i] = formatMove(rec[i], count + 1) end
        lines[#lines + 1] = t("recommended", { moves = table.concat(top, "  ") })
    else
        lines[#lines + 1] = t("no_book")
    end
    return table.concat(lines, "\n")
end)

hc.ui.addTab("opening", t("tab_title"), function()
    local g = hc.game.current()
    if not g or not g.fen then return t("no_game") end
    local last, isBook, rec, count = context(g)
    local lines = { t("tab_heading"), "" }
    if last then
        lines[#lines + 1] = isBook and t("in_book", { move = last }) or t("out_book", { move = last })
    else
        lines[#lines + 1] = t("start_position")
    end
    lines[#lines + 1] = ""
    if #rec > 0 then
        lines[#lines + 1] = t("recommended_long")
        for i, uci in ipairs(rec) do
            lines[#lines + 1] = "  " .. formatMove(uci, count + 1)
            if i >= 12 then break end
        end
    else
        lines[#lines + 1] = t("no_book")
    end
    lines[#lines + 1] = ""
    lines[#lines + 1] = t("fen") .. ": " .. tostring(g.fen)
    return table.concat(lines, "\n")
end)
