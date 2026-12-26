-- Tabs' prompt for cmd with Clink: folder, git branch and time, then a mark that turns red after a failed command.
-- Tabs puts this file on CLINK_PATH only when you have no prompt of your own.
local function branch(dir)
    while dir and dir ~= "" do
        local git = path.join(dir, ".git")
        if os.isfile(git) then -- a worktree: the file says where its git folder is
            local f = io.open(git)
            local at = f and (f:read("*l") or ""):match("^gitdir:%s*(.-)%s*$")
            if f then f:close() end
            if at then git = (at:match("^%a:") or at:match("^/")) and at or path.join(dir, at) end
        end
        local f = io.open(path.join(git, "HEAD"))
        if f then
            local head = f:read("*l") or ""
            f:close()
            return head:match("^ref: refs/heads/(.+)$") or head:sub(1, 8)
        end
        local up = path.toparent(dir)
        if up == dir then return end
        dir = up
    end
end

local prompt = clink.promptfilter(90)
function prompt:filter()
    local cwd = os.getcwd()
    local b = branch(cwd)
    local line = "\027[1;36m" .. cwd .. "\027[0m"
    if b then line = line .. " \027[90mon\027[0m \027[35m" .. b .. "\027[0m" end
    line = line .. "  \027[90m" .. os.date("%H:%M") .. "\027[0m"
    local mark = (os.geterrorlevel and os.geterrorlevel() ~= 0) and "\027[31m" or "\027[32m"
    -- the first part is invisible and tells Tabs the folder; false stops later filters from changing the prompt
    return "\027]9;9;" .. cwd .. "\027\\" .. line .. "\n" .. mark .. "❯\027[0m ", false
end
