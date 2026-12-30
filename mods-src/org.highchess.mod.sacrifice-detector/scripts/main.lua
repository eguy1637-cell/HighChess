
-- «Детектор жертв»: правило классификации тихих жертв фигур.
local function parse(fen)
    local board = {}
    local boardStr = tostring(fen or ""):match("^([^%s]+)") or ""
    local rank, file = 8, 1
    for i = 1, #boardStr do
        local ch = boardStr:sub(i, i)
        if ch == "/" then
            rank = rank - 1
            file = 1
        elseif ch:match("%d") then
            file = file + tonumber(ch)
        else
            board[(rank - 1) * 8 + file] = ch
            file = file + 1
        end
    end
    return board
end

local function at(board, f, r)
    if f < 1 or f > 8 or r < 1 or r > 8 then return nil end
    return board[(r - 1) * 8 + f]
end

local function isWhite(ch)
    return ch >= "A" and ch <= "Z"
end

local function attacked(board, f, r, byWhite)
    local pawnDir = byWhite and -1 or 1
    for _, df in ipairs({ -1, 1 }) do
        local ch = at(board, f + df, r + pawnDir)
        if ch and isWhite(ch) == byWhite and ch:lower() == "p" then return true end
    end
    for _, d in ipairs({ {1,2},{2,1},{-1,2},{-2,1},{1,-2},{2,-1},{-1,-2},{-2,-1} }) do
        local ch = at(board, f + d[1], r + d[2])
        if ch and isWhite(ch) == byWhite and ch:lower() == "n" then return true end
    end
    for df = -1, 1 do
        for dr = -1, 1 do
            if df ~= 0 or dr ~= 0 then
                local ch = at(board, f + df, r + dr)
                if ch and isWhite(ch) == byWhite and ch:lower() == "k" then return true end
            end
        end
    end
    local function ray(df, dr, kinds)
        local cf, cr = f + df, r + dr
        while true do
            local ch = at(board, cf, cr)
            if not ch then return false end
            if isWhite(ch) == byWhite then
                return kinds[ch:lower()] == true
            end
            cf = cf + df
            cr = cr + dr
        end
    end
    if ray(1, 0, { r = true, q = true }) or ray(-1, 0, { r = true, q = true }) then return true end
    if ray(0, 1, { r = true, q = true }) or ray(0, -1, { r = true, q = true }) then return true end
    if ray(1, 1, { b = true, q = true }) or ray(1, -1, { b = true, q = true }) then return true end
    if ray(-1, 1, { b = true, q = true }) or ray(-1, -1, { b = true, q = true }) then return true end
    return false
end

local function square(sq)
    local f = sq:byte(1) - 96
    local r = tonumber(sq:sub(2, 2)) or 0
    return f, r
end

hc.analysis.registerRule("quiet-sacrifice", "Тихая жертва", "brilliant", function(ctx)
    local uci = tostring(ctx.uci or "")
    local san = tostring(ctx.san or "")
    if #uci < 4 or san:find("x", 1, true) then return false end
    local loss = tonumber(ctx.cpLoss) or 0
    if loss > 120 then return false end
    local before = parse(ctx.before)
    local fromF, fromR = square(uci:sub(1, 2))
    local piece = at(before, fromF, fromR)
    if not piece then return false end
    local kind = piece:lower()
    if kind ~= "q" and kind ~= "r" and kind ~= "b" and kind ~= "n" then return false end
    local after = parse(ctx.after)
    local toF, toR = square(uci:sub(3, 4))
    local opponentIsWhite = not isWhite(piece)
    return attacked(after, toF, toR, opponentIsWhite)
end)
